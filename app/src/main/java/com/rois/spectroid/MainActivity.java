package com.rois.spectroid;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity
        implements SpectrumEngine.Listener, SpectrumEngine.ErrorListener, RecordsDialog.Host {

    private static final int REQ_AUDIO = 1;
    private static final float DB_TOP = -10f;
    // ---- peak labels ----
    private static final int PEAK_CANDIDATES = 8; // at least this many found before the 峰谷 visibility filter, then cut to the configured count

    private SharedPreferences prefs;
    private Style.Palette pal;

    // ---- settings ----
    private int lang = 0; // 0 = 中文, 1 = English
    private int styleIndex = Style.CLASSIC;
    // 自定义风格的细节配置（只在 Style.CUSTOM 风格下生效）
    private boolean curveFill = false;
    private int curveStroke = Style.STROKE_NORMAL;
    private int bgRgb = Style.DEFAULT_BG_RGB;
    private int curveRgb = Style.DEFAULT_CURVE_RGB;
    private int buttonRgb = Style.DEFAULT_BUTTON_RGB;
    private int textRgb = Style.DEFAULT_TEXT_RGB;
    private int peakRgb = Style.DEFAULT_PEAK_RGB;
    private int waterfallRgb = Style.DEFAULT_WATERFALL_RGB;
    private int compassCenterRgb = Style.DEFAULT_COMPASS_CENTER_RGB;
    private int gridLevel = Style.GRID_STANDARD;
    private int axisLevel = Style.AXIS_STANDARD;
    private int waterfallPct = WaterfallView.DEFAULT_HEIGHT_PCT; // 瀑布图高度（占频谱+瀑布区域的百分比）
    private int windowType = SpectrumCore.WIN_HANN; // 窗函数
    private float smoothAlpha = SpectrumEngine.DEFAULT_SMOOTH_ALPHA; // 指数平滑系数 α（1 = 关闭）
    private boolean subtractDc = true; // 去除直流：每帧减去平均值
    private float transformMs = SpectrumEngine.DEFAULT_TRANSFORM_MS; // 目标变换间隔（毫秒）
    private float rangeLo = 20f; // configured full-view frequency range (0 = default end)
    private float rangeHi = 500f;
    private int fftSize = 4096;
    private int noiseStrength = 0; // 0 off, 1 on
    private float noiseWindowSec = (float) NoiseSuppressor.DEFAULT_WINDOW_SECONDS; // 过滤区间时长（秒）
    private float dbBottom = DbFloor.DEFAULT_DB;
    private boolean showPeaks = true;
    private boolean peakUnit = false; // 峰值标注是否带 " Hz" 单位
    private boolean peakDb = false;   // 峰值标注是否带 dB 数值
    private int peakCount = PeakStabilizer.DEFAULT_PEAKS; // 最多显示几个峰值标注 (1–10)
    private boolean compassOn = true; // 罗盘条开关
    private boolean compassAngle = false; // 罗盘方位文字：false = 方位，true = 角度
    private int logTickMode = SpectrumView.LOG_TICKS_125; // 对数轴刻度：1-2-5 或标准数系 R20/R10
    private boolean logSubdivide12 = true; // 对数轴：100–200 等 1–2 段细分成 10 格
    private boolean enhanceOn = false; // 峰谷增强: peaks keep their level, valleys and flanks sink (see PeakValley)
    // 峰谷增强档位: strength 0–120 (see PeakValley); the live effect is eased toward it
    private float enhSuppressDb = PeakValley.DEFAULT_STRENGTH_DB;
    private static final float ENH_RAMP_SECONDS = 0.5f; // 档位/开关变化的平滑过渡时间常数
    private float enhSuppressEff = 0f; // strength actually in effect right now (ramped); 0 = no shaping

    // ---- model ----
    private final FreqAxis axis = new FreqAxis();
    private final FrequencyMask mask = new FrequencyMask();

    // ---- views ----
    private CompassView compassView;
    private FrameLayout compassRow;
    private SpectrumView spectrumView;
    private WaterfallView waterfallView;
    private LinearLayout.LayoutParams spectrumLp, waterfallLp; // weights follow waterfallPct
    private Button btnPause, btnNoise, btnEnhance, btnDbBottom, btnSave, btnSettings;
    private SnapshotStore snapshotStore;
    private RecordsDialog recordsDialog;
    private CompassController compass;

    // ---- data ----
    private final Object frameLock = new Object();
    private float[] uiDb;      // filtered spectrum as received (unshaped; source for 峰谷增强)
    private float[] dispBuf;   // reusable output buffer for the shaped spectrum
    private float[] dispDb;    // spectrum currently shown (uiDb shaped by 峰谷增强, or uiDb itself)
    private float[] pendingDb;
    private float[] uiRaw;     // raw spectrum (waterfall filter band)
    private float[] pendingRaw;
    private int pendingRate;
    private int pendingFft;
    private boolean framePending;
    private double binHz = 1;
    private int sampleRate = 48000;
    private int lastFft = 0;
    private boolean hasData = false;
    private List<PeakFinder.Peak> peaks = Collections.emptyList();
    private final PeakStabilizer peakStabilizer = new PeakStabilizer();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SpectrumEngine engine;
    private boolean pausedByUser = false;
    private boolean recording = false; // 「录制」进行中（再点一次结束并保存）
    private static final long MAX_RECORD_MS = 30_000L; // 最长录制 30 秒；到上限自动结束
    private static final int MAX_RECORD_FRAMES = 6000; // 帧数上限（高帧率兜底）
    private static final long MAX_RECORD_FLOATS = 8_000_000L; // 约 32 MB，避免高 FFT 录制占用过多内存
    private final List<float[]> recFrames = new ArrayList<>();
    private final List<Integer> recTimesMs = new ArrayList<>();
    private long recStartWallMs;
    private long recFloatCount;


    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            float[] db, raw;
            int sr, fft;
            synchronized (frameLock) {
                if (!framePending || pendingDb == null || pendingRaw == null) return;
                framePending = false;
                float[] t = pendingDb;
                pendingDb = uiDb;
                uiDb = t;
                float[] r = pendingRaw;
                pendingRaw = uiRaw;
                uiRaw = r;
                sr = pendingRate;
                fft = pendingFft;
            }
            onFrame(uiRaw, uiDb, sr, fft);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("spectroid_prefs", MODE_PRIVATE);
        snapshotStore = new SnapshotStore(new File(getFilesDir(), SnapshotStore.DIR_NAME));
        loadSettings();
        pal = Style.get();
        getWindow().setStatusBarColor(pal.bg);
        getWindow().setNavigationBarColor(pal.panel);
        buildUi();
        compass = new CompassController(this, compassView);
        recordsDialog = new RecordsDialog(this, snapshotStore, this);
        applySettingsToViews();
    }

    // ------------------------------------------------------------------ settings persistence

    private void loadSettings() {
        Str.load(prefs);
        lang = Str.english() ? 1 : 0;
        Style.load(prefs);
        styleIndex = Style.index();
        curveFill = Style.customCurveFill();
        curveStroke = Style.customCurveStroke();
        bgRgb = Style.customBgRgb();
        curveRgb = Style.customCurveRgb();
        buttonRgb = Style.customButtonRgb();
        textRgb = Style.customTextRgb();
        peakRgb = Style.customPeakRgb();
        waterfallRgb = Style.customWaterfallRgb();
        compassCenterRgb = Style.customCompassCenterRgb();
        gridLevel = Style.customGridLevel();
        axisLevel = Style.customAxisLevel();
        waterfallPct = WaterfallView.clampHeightPct(prefs.getInt("waterfallPct", WaterfallView.DEFAULT_HEIGHT_PCT));
        windowType = SpectrumCore.clampWindowType(prefs.getInt("windowType", SpectrumCore.WIN_HANN));
        smoothAlpha = SpectrumEngine.clampSmoothAlpha(prefs.getFloat("smoothAlpha", SpectrumEngine.DEFAULT_SMOOTH_ALPHA));
        subtractDc = prefs.getBoolean("subtractDc", true);
        transformMs = SpectrumEngine.clampTransformMs(prefs.getFloat("transformMs", SpectrumEngine.DEFAULT_TRANSFORM_MS));
        fftSize = prefs.getInt("fft", 4096);
        if (fftSize < SettingsDialog.MIN_FFT || fftSize > SettingsDialog.MAX_FFT
                || (fftSize & (fftSize - 1)) != 0) {
            fftSize = 4096;
        }
        noiseStrength = prefs.getInt("noise", 0) > 0 ? 1 : 0; // on/off (档位 lives in noiseWindowSec)
        boolean hasSavedWindow = prefs.contains("noiseWindow");
        noiseWindowSec = (float) NoiseSuppressor.clampWindow(prefs.getFloat("noiseWindow", (float) NoiseSuppressor.DEFAULT_WINDOW_SECONDS));
        if (!prefs.getBoolean("noisePresetV3", false)) {
            // 上一版档位 1 / 2 / 5 秒整体下调为 0.5 / 1 / 3 秒：已保存过的旧档位迁移一次
            if (hasSavedWindow && prefs.getBoolean("noisePresetV2", false)) {
                noiseWindowSec = (float) NoiseSuppressor.migrateRaisedWindow(noiseWindowSec);
            }
            // 迁移结果立刻落盘：否则 Activity 重建时会按原值读回，档位变成“自定义”
            prefs.edit().putBoolean("noisePresetV3", true).putBoolean("noisePresetV2", true)
                    .putFloat("noiseWindow", noiseWindowSec).apply();
        }
        if (noiseWindowSec <= 0f) { // old "0 s = off" setting: off with the default window
            noiseStrength = 0;
            noiseWindowSec = (float) NoiseSuppressor.DEFAULT_WINDOW_SECONDS;
        }
        dbBottom = DbFloor.clamp(prefs.getFloat("dbBottom", DbFloor.DEFAULT_DB));
        // 动态默认档位从 中 (90 dB, -100) 改为 大 (110 dB, -120)：旧默认值一次性迁到新默认
        if (!prefs.getBoolean("dbDefaultV2", false)) {
            if (dbBottom == -100f) dbBottom = DbFloor.DEFAULT_DB;
            prefs.edit().putBoolean("dbDefaultV2", true).putFloat("dbBottom", dbBottom).apply();
        }
        showPeaks = prefs.getBoolean("peaks", true);
        peakUnit = prefs.getBoolean("peakUnit", true);
        // “Hz 单位”默认改为打开：旧版本默认关闭，旧安装一次性打开
        if (!prefs.getBoolean("peakUnitDefaultV2", false)) {
            peakUnit = true;
            prefs.edit().putBoolean("peakUnit", true).putBoolean("peakUnitDefaultV2", true).apply();
        }
        peakDb = prefs.getBoolean("peakDb", false);
        peakCount = PeakStabilizer.clampCount(prefs.getInt("peakCount", PeakStabilizer.DEFAULT_PEAKS));
        compassOn = prefs.getBoolean("compassOn", true);
        compassAngle = prefs.getBoolean("compassAngle", false);
        enhanceOn = prefs.getInt("enhance", 0) > 0;
        enhSuppressDb = PeakValley.clamp(prefs.getFloat("enhSuppress", PeakValley.DEFAULT_STRENGTH_DB));
        // 峰谷档位迁移（一次性）：旧高档 50/100 → 120；档位改为等距 30/60/120 后，旧低 20 → 30、旧中 35 → 60。
        // 迁移结果立刻落盘，否则用户之后自定义成同样的数值会在下次启动时被误迁
        if (!prefs.getBoolean("enhPresetV3", false)) {
            if (enhSuppressDb == 20f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW];
            } else if (enhSuppressDb == 35f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM];
            } else if (enhSuppressDb == 50f || enhSuppressDb == 100f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH];
            }
            prefs.edit().putBoolean("enhPresetV3", true)
                    .putFloat("enhSuppress", enhSuppressDb).apply();
        }
        // 峰谷档位迁移（一次性）：低/中提档 30/60 → 60/90（高仍为 120）。
        // 同样立刻落盘，避免之后自定义成 30/60 在下次启动被误迁
        if (!prefs.getBoolean("enhPresetV4", false)) {
            if (enhSuppressDb == 30f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW];
            } else if (enhSuppressDb == 60f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM];
            }
            prefs.edit().putBoolean("enhPresetV4", true)
                    .putFloat("enhSuppress", enhSuppressDb).apply();
        }
        // 峰谷档位迁移（一次性）：压制比例改为 低 30 % / 中 70 %，旧 60/90 → 36/84
        if (!prefs.getBoolean("enhPresetV5", false)) {
            if (enhSuppressDb == 60f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW];
            } else if (enhSuppressDb == 90f) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM];
            }
            prefs.edit().putBoolean("enhPresetV5", true)
                    .putFloat("enhSuppress", enhSuppressDb).apply();
        }
        axis.setLog(prefs.getBoolean("log", true));
        logTickMode = prefs.getInt("logTicks", SpectrumView.LOG_TICKS_125);
        if (logTickMode != SpectrumView.LOG_TICKS_125 && logTickMode != SpectrumView.LOG_TICKS_RENARD) {
            logTickMode = SpectrumView.LOG_TICKS_125;
        }
        logSubdivide12 = prefs.getBoolean("logSub12", true);
        rangeLo = prefs.getFloat("rangeLo", 20f);
        rangeHi = prefs.getFloat("rangeHi", 500f);
        if (!prefs.getBoolean("rangeDefaultV4", false)) {
            // 旧版本默认是全范围（0/0）、20–200 Hz 或误设的 200–500 Hz；新版本默认 20–500 Hz（中低频噪音）
            boolean oldDefault = rangeHi <= 0f
                    || (Math.abs(rangeLo - 20f) < 0.01f && Math.abs(rangeHi - 200f) < 0.01f)
                    || (Math.abs(rangeLo - 200f) < 0.01f && Math.abs(rangeHi - 500f) < 0.01f);
            if (oldDefault) {
                rangeLo = 20f;
                rangeHi = 500f;
            }
            prefs.edit().putBoolean("rangeDefaultV4", true)
                    .putFloat("rangeLo", rangeLo).putFloat("rangeHi", rangeHi).apply();
        }
        if (rangeHi <= 0f || rangeLo < 0f || rangeHi <= rangeLo) {
            rangeLo = 0f;
            rangeHi = 0f;
        }
        axis.setRange(rangeLo, rangeHi);
        mask.lowCutHz = prefs.getFloat("lowCut", 0f);
        mask.deserialize(prefs.getString("bands", ""));
    }

    private void persist() {
        prefs.edit()
                .putString("lang", lang == 1 ? "en" : "zh")
                .putInt("style", styleIndex)
                .putBoolean("styleCurveFill", curveFill)
                .putInt("styleCurveStroke", curveStroke)
                .putInt("styleBgRgb", bgRgb)
                .putInt("styleCurveRgb", curveRgb)
                .putInt("styleButtonRgb", buttonRgb)
                .putInt("styleTextRgb", textRgb)
                .putInt("stylePeakRgb", peakRgb)
                .putInt("styleWaterfallRgb", waterfallRgb)
                .putInt("styleCompassCenterRgb", compassCenterRgb)
                .putInt("styleGridLevel", gridLevel)
                .putInt("styleAxisLevel", axisLevel)
                .putInt("fft", fftSize)
                .putInt("windowType", windowType)
                .putFloat("transformMs", transformMs)
                .putFloat("smoothAlpha", smoothAlpha)
                .putBoolean("subtractDc", subtractDc)
                .putInt("waterfallPct", waterfallPct)
                .putInt("noise", noiseStrength)
                .putFloat("noiseWindow", noiseWindowSec)
                .putFloat("dbBottom", dbBottom)
                .putBoolean("peaks", showPeaks)
                .putBoolean("peakUnit", peakUnit)
                .putBoolean("peakDb", peakDb)
                .putInt("peakCount", peakCount)
                .putBoolean("compassOn", compassOn)
                .putBoolean("compassAngle", compassAngle)
                .putInt("enhance", enhanceOn ? 1 : 0)
                .putFloat("enhSuppress", enhSuppressDb)
                .putBoolean("log", axis.isLog())
                .putInt("logTicks", logTickMode)
                .putBoolean("logSub12", logSubdivide12)
                .putFloat("rangeLo", rangeLo)
                .putFloat("rangeHi", rangeHi)
                .putFloat("lowCut", mask.lowCutHz)
                .putString("bands", mask.serialize())
                .apply();
    }

    private void applySettingsToViews() {
        spectrumView.setShowPeaks(showPeaks);
        spectrumView.setShowPeakUnit(peakUnit);
        spectrumView.setShowPeakDb(peakDb);
        spectrumView.setLogTickMode(logTickMode);
        spectrumView.setLogSubdivide12(logSubdivide12);
        spectrumView.setDbRange(DB_TOP, dbBottom);
        waterfallView.setDbRange(DB_TOP, dbBottom);
        waterfallView.setFilterZone(
                NoiseSuppressor.depthForStrength(noiseStrength, 48000,
                        SpectrumEngine.hopSamples(transformMs, 48000), noiseWindowSec));
        enhSuppressEff = 0f; // no shaping yet: eases in from the first frame on
        updateNoiseButton();
        updateEnhanceButton();
        updateDbBottomButton();
        updatePauseButton();
        updateRecordingButton();
    }

    // ------------------------------------------------------------------ UI construction

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private Button smallButton(String text) {
        return Ui.button(this, text);
    }

    private TextView label(String text, float sizeSp, int color) {
        return Ui.label(this, text, sizeSp, color);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(pal.bg);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- compass row ----
        // 罗盘条铺满整行：中心刻度 + 正中的度数读数（无右侧文字，保证中心 = 屏幕正中）
        compassRow = new FrameLayout(this);
        compassRow.setBackgroundColor(pal.panel);
        compassView = new CompassView(this);
        compassView.setAngleLabels(compassAngle);
        compassRow.addView(compassView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(compassRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
        compassRow.setVisibility(compassOn ? View.VISIBLE : View.GONE);

        // ---- plots ----
        LinearLayout plots = new LinearLayout(this);
        plots.setOrientation(LinearLayout.VERTICAL);
        spectrumView = new SpectrumView(this);
        spectrumLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 100f - waterfallPct);
        plots.addView(spectrumView, spectrumLp);
        waterfallView = new WaterfallView(this);
        waterfallLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, waterfallPct);
        plots.addView(waterfallView, waterfallLp);
        col.addView(plots, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        spectrumView.setAxis(axis);
        spectrumView.setMask(mask);
        waterfallView.setAxis(axis);
        waterfallView.setMask(mask);

        // ---- bottom toolbar (自适应：始终一行，放不下时统一缩小字号) ----
        AdaptiveButtonBar bar = new AdaptiveButtonBar(this, dp(2), dp(2));
        bar.setBackgroundColor(pal.panel);
        bar.setPadding(dp(4), dp(6), dp(4), dp(6));
        btnPause = smallButton(Str.s("暂停"));
        btnNoise = smallButton(Str.s("去除杂音")); // accent color = on, plain = off
        btnEnhance = smallButton(Str.s("峰谷增强")); // accent color = on, plain = off
        btnDbBottom = smallButton(Str.s("动态范围")); // real label set in updateDbBottomButton
        btnSave = smallButton(Str.s("录制")); // 录制: first tap starts, second tap ends and saves
        btnSettings = smallButton(Str.s("设置"));
        Button[] btns = {btnPause, btnNoise, btnEnhance, btnDbBottom, btnSave, btnSettings};
        for (Button b : btns) {
            b.setPadding(dp(9), dp(6), dp(9), dp(6));
            b.setMaxLines(1);
            b.setEllipsize(TextUtils.TruncateAt.END);
            bar.addView(b);
        }
        col.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        btnPause.setOnClickListener(v -> togglePause());
        btnNoise.setOnClickListener(v -> cycleNoise());
        btnEnhance.setOnClickListener(v -> cycleEnhance());
        btnDbBottom.setOnClickListener(v -> cycleDbBottom());
        btnSave.setOnClickListener(v -> toggleRecording());
        btnSettings.setOnClickListener(v -> showSettingsDialog());

        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        if (compassOn) compass.start();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
        } else if (!pausedByUser) {
            startEngine();
        }
        // a record may have been renamed / deleted in the viewer while the list was open
        recordsDialog.refreshIfOpen();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopEngine();
        compass.stop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_AUDIO) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (!pausedByUser) startEngine();
        } else {
            Toast.makeText(this, Str.s("需要麦克风权限才能分析频谱"), Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ engine

    private void startEngine() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        stopEngine();
        int bins = fftSize / 2 + 1;
        synchronized (frameLock) {
            uiDb = new float[bins];
            pendingDb = new float[bins];
            uiRaw = new float[bins];
            pendingRaw = new float[bins];
            dispBuf = new float[bins];
            dispDb = null;
            framePending = false;
        }
        hasData = false;
        peaks = Collections.emptyList();
        peakStabilizer.clear();
        spectrumView.clearData();
        // the waterfall is kept: continuing after 暂停 continues the existing rows
        // instead of starting from scratch
        engine = new SpectrumEngine(fftSize, noiseStrength, noiseWindowSec, this, this);
        engine.setWindowType(windowType);
        engine.setSmoothAlpha(smoothAlpha);
        engine.setSubtractDc(subtractDc);
        engine.setTransformMs(transformMs);
        engine.start();
        pausedByUser = false;
        updatePauseButton();
    }

    private void stopEngine() {
        if (engine != null) {
            engine.stop();
            engine = null;
        }
    }

    private void togglePause() {
        if (pausedByUser) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
                return;
            }
            pausedByUser = false;
            startEngine();
        } else {
            pausedByUser = true;
            stopEngine();
            updatePauseButton();
        }
    }

    @Override
    public void onSpectrum(float[] rawDb, float[] db, int sr, int fft, long timeMs) {
        synchronized (frameLock) {
            if (pendingDb == null || pendingDb.length != db.length) {
                pendingDb = new float[db.length];
                pendingRaw = new float[db.length];
            }
            System.arraycopy(db, 0, pendingDb, 0, db.length);
            if (rawDb != null && rawDb.length >= db.length) {
                System.arraycopy(rawDb, 0, pendingRaw, 0, db.length);
            } else {
                System.arraycopy(db, 0, pendingRaw, 0, db.length);
            }
            pendingRate = sr;
            pendingFft = fft;
            framePending = true;
        }
        ui.removeCallbacks(frameRunnable);
        ui.post(frameRunnable);
    }

    @Override
    public void onAudioError(String message) {
        ui.post(() -> {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            pausedByUser = true;
            updatePauseButton();
        });
    }

    private void onFrame(float[] rawDb, float[] db, int sr, int fft) {
        if (fft != lastFft || sr != sampleRate) {
            lastFft = fft;
            sampleRate = sr;
            binHz = (double) sr / fft;
            if (Math.abs(axis.getNyquist() - sr / 2.0) > 1.0) {
                axis.setNyquist(sr / 2.0);
            }
        }
        hasData = true;
        // 峰谷增强 eases toward its 档位 (or 0 while off), so switching it on/off or changing the
        // 档位 fades over the next frames instead of making a hard step
        stepEnhanceRamp(enhanceOn ? enhSuppressDb : 0f, sr);
        // when 去杂音 is on, db is the filtered spectrum (after the 过滤区间), otherwise the raw
        // one: shaping this keeps transient spikes from being emphasized when filtering is on
        float[] disp = shapeForDisplay(db, binHz);
        showSpectrum(disp);
        // waterfall: the 过滤区间 band always shows the raw spectrum exactly as computed (never
        // shaped by 峰谷增强 or any other effect); only the rows below it get the filtered,
        // shaped spectrum.
        waterfallView.onSpectrum(rawDb, disp, binHz);
        waterfallView.setFilterZone(
                NoiseSuppressor.depthForStrength(noiseStrength, sr,
                        SpectrumEngine.hopSamples(transformMs, sr), noiseWindowSec));
        if (recording) captureRecordingFrame(db);
    }

    /** Stores one frame of the running recording (filtered/unfiltered spectrum as shown). */
    private void captureRecordingFrame(float[] db) {
        if (db == null || db.length == 0) return;
        long now = System.currentTimeMillis();
        if (!recFrames.isEmpty() && recFrames.get(0).length != db.length) {
            // FFT size changed mid-recording: restart the sequence at the new size
            recFrames.clear();
            recTimesMs.clear();
            recFloatCount = 0;
            recStartWallMs = now;
            waterfallView.markRecordStart();
        }
        if (now - recStartWallMs >= MAX_RECORD_MS
                || recFloatCount + db.length > MAX_RECORD_FLOATS) {
            Toast.makeText(this, Str.s("录制已达上限，自动结束"), Toast.LENGTH_SHORT).show();
            finishRecording();
            return;
        }
        recFrames.add(db.clone());
        recFloatCount += db.length;
        recTimesMs.add((int) Math.min(Integer.MAX_VALUE, now - recStartWallMs));
        if (recFrames.size() >= MAX_RECORD_FRAMES) {
            Toast.makeText(this, Str.s("录制已达上限，自动结束"), Toast.LENGTH_SHORT).show();
            finishRecording();
        }
    }

    /** True while the 峰谷增强 shaping is visible, including the fade-out after switching it off. */
    private boolean enhancing() {
        return enhSuppressEff > 0.05f;
    }

    /**
     * Returns the spectrum to display: {@code db} shaped by 峰谷增强 at the current effective
     * strength, or {@code db} itself when the effect is off (nothing is copied then).
     */
    private float[] shapeForDisplay(float[] db, double binHz) {
        if (db == null || !enhancing()) return db;
        if (dispBuf == null || dispBuf.length != db.length) dispBuf = new float[db.length];
        PeakValley.shapeSpectrum(db, db.length, dispBuf, binHz, enhSuppressEff, dbBottom);
        return dispBuf;
    }

    /**
     * Re-shapes the last frame and shows it at once: used while paused, when no new frames
     * arrive to pick up a 峰谷增强 change.
     */
    private void reshapeAndShow() {
        if (!hasData || uiDb == null) return;
        showSpectrum(shapeForDisplay(uiDb, binHz), true);
    }

    /** Hands a (possibly shaped) spectrum to the curve view and refreshes peaks. */
    private void showSpectrum(float[] disp) {
        showSpectrum(disp, false);
    }

    private void showSpectrum(float[] disp, boolean immediatePeaks) {
        dispDb = disp;
        spectrumView.setData(disp, binHz);
        refreshPeaksAndInfo(immediatePeaks);
    }

    /** Re-detects peaks on the spectrum currently shown and updates everything that uses them. */
    private void refreshPeaksAndInfo(boolean immediate) {
        peaks = peakStabilizer.update(findVisiblePeaks(), immediate, dispDb, peakCount);
        spectrumView.setPeaks(peaks);
        spectrumView.invalidate();
    }

    /**
     * Detects peaks on the curve actually drawn ({@link #dispDb}: the processed spectrum shaped by
     * 峰谷增强 when it is on, the unshaped spectrum otherwise), so every peak the user sees — e.g.
     * a needle at 峰谷 高 that only looks like a shoulder on the raw spectrum — gets a label, and
     * peaks that shaping pressed flat into the floor do not. Only the currently visible frequency
     * range (the view's zoom/pan state) is searched, so off-screen peaks never take label slots.
     * The threshold is relative, not an absolute dBFS floor: a peak must be above the display
     * floor {@code dbBottom} and at most 30 dB below the strongest point in view. When shaping
     * lowered the flanks, the peak's frequency and level are re-estimated on the unshaped
     * spectrum ({@link #uiDb}) for sub-bin accuracy. Returns up to {@link #peakCount} strongest
     * peaks, strongest first.
     */
    private List<PeakFinder.Peak> findVisiblePeaks() {
        float[] curve = dispDb;
        if (curve == null || curve.length < 5) curve = uiDb;
        if (curve == null || curve.length < 5) return Collections.emptyList();
        int count = PeakStabilizer.clampCount(peakCount);
        int candidates = Math.max(PEAK_CANDIDATES, count * 2);
        List<PeakFinder.Peak> found = PeakFinder.find(curve, binHz, mask, dbBottom,
                axis.getLowFreq(), axis.getHighFreq(), candidates);
        if (uiDb != null && uiDb != curve && uiDb.length == curve.length) {
            List<PeakFinder.Peak> refined = new ArrayList<>(found.size());
            for (int i = 0; i < found.size(); i++) {
                PeakFinder.Peak raw = PeakFinder.onCurve(found.get(i), uiDb, binHz);
                refined.add(raw != null ? raw : found.get(i));
            }
            found = refined;
        }
        return new ArrayList<>(found.subList(0, Math.min(count, found.size())));
    }

    /**
     * Eases the effective enhancement strength toward {@code targetDb} once per frame, so that
     * switching the effect on/off or changing its 档位 fades in/out on both the live curve and
     * the new waterfall rows instead of making a hard step.
     */
    private void stepEnhanceRamp(float targetDb, int sr) {
        double hopSec = SpectrumEngine.hopSamples(transformMs, sr) / (double) sr;
        float alpha = (float) (1.0 - Math.exp(-hopSec / ENH_RAMP_SECONDS));
        enhSuppressEff += (targetDb - enhSuppressEff) * alpha;
        if (Math.abs(targetDb - enhSuppressEff) < 0.05f) enhSuppressEff = targetDb;
    }

    // ------------------------------------------------------------------ mask

    private void afterMaskChanged() {
        if (hasData && dispDb != null) {
            refreshPeaksAndInfo(true);
        } else {
            spectrumView.invalidate();
        }
        waterfallView.invalidate();
    }

    // ------------------------------------------------------------------ toolbar actions

    private void updateNoiseButton() {
        if (noiseStrength == 0) {
            btnNoise.setText(Str.s("去除杂音:关"));
        } else {
            String preset = NoiseSuppressor.presetName(noiseWindowSec);
            btnNoise.setText(Str.s("去除杂音:") + (preset != null ? preset : Str.s("自定义")));
        }
        btnNoise.setTextColor(noiseStrength == 0 ? pal.text : pal.accent); // accent = 生效中
    }

    private void updateEnhanceButton() {
        if (!enhanceOn) {
            btnEnhance.setText(Str.s("峰谷增强:关"));
        } else {
            String preset = PeakValley.presetName(enhSuppressDb);
            btnEnhance.setText(Str.s("峰谷增强:") + (preset != null ? preset : Str.s("自定义")));
        }
        btnEnhance.setTextColor(enhanceOn ? pal.accent : pal.text); // accent color = on, plain = off
    }

    /** 暂停/继续: accent while paused so the frozen state is visible on the button. */
    private void updatePauseButton() {
        btnPause.setText(pausedByUser ? Str.s("继续") : Str.s("暂停"));
        btnPause.setTextColor(pausedByUser ? pal.accent : pal.text);
    }

    /** 录制: first tap starts recording, second tap ends it and saves the spectrum, then lists records. */
    private void toggleRecording() {
        if (!recording) {
            if (!hasData || uiDb == null) {
                Toast.makeText(this, Str.s("暂无频谱数据，请等第一帧出现后再开始录制"), Toast.LENGTH_SHORT).show();
                return;
            }
            recording = true;
            recFrames.clear();
            recTimesMs.clear();
            recFloatCount = 0;
            recStartWallMs = System.currentTimeMillis();
            waterfallView.markRecordStart();
            updateRecordingButton();
            return;
        }
        finishRecording();
    }

    /** Ends the running recording, builds the snapshot (with all captured frames) and saves it. */
    private void finishRecording() {
        if (!recording) return;
        recording = false;
        waterfallView.markRecordEnd();
        updateRecordingButton();
        long now = System.currentTimeMillis();
        Snapshot s = captureSnapshot(Snapshot.defaultName(now));
        int n = recFrames.size();
        if (n > 0) {
            int t0 = recTimesMs.get(0);
            float[][] frames = new float[n][];
            int[] times = new int[n];
            for (int i = 0; i < n; i++) {
                frames[i] = recFrames.get(i);
                times[i] = Math.max(0, recTimesMs.get(i) - t0);
            }
            s.frames = frames;
            s.frameTimesMs = times;
            s.recordMs = times[n - 1];
        }
        recFrames.clear();
        recTimesMs.clear();
        recFloatCount = 0;
        if (snapshotStore.save(s) == null) {
            Toast.makeText(this, Str.s("保存失败"), Toast.LENGTH_SHORT).show();
            return;
        }
        showRecordsDialog();
    }

    /** 「录制」/「结束」: accent while recording so the active state is visible. */
    private void updateRecordingButton() {
        btnSave.setText(recording ? Str.s("结束") : Str.s("录制"));
        btnSave.setTextColor(recording ? pal.accent : pal.text);
    }


    /**
     * 主界面“峰谷”按钮: cycles the enhancement 档位 关 → 低 → 中 → 高 → 关. The 档位 changes how
     * strongly the current spectrum is shaped (peaks kept, valleys and flanks lowered, so peaks
     * stand out and get narrower); it works on every frame, no detection involved. With a custom
     * value set in Settings the button just switches the enhancement on and off.
     */
    private void cycleEnhance() {
        if (!enhanceOn) {
            if (PeakValley.presetFor(enhSuppressDb) < 0) {
                setEnhance(true); // custom value from Settings: keep it, just switch on
            } else {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_LOW];
                setEnhance(true);
            }
        } else {
            int cur = PeakValley.presetFor(enhSuppressDb);
            if (cur == PeakValley.PRESET_LOW) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_MEDIUM];
                applyEnhanceSuppress();
            } else if (cur == PeakValley.PRESET_MEDIUM) {
                enhSuppressDb = PeakValley.PRESET_STRENGTH_DB[PeakValley.PRESET_HIGH];
                applyEnhanceSuppress();
            } else {
                setEnhance(false); // highest preset or custom -> off
            }
        }
    }

    /**
     * Applies the current 峰谷增强 档位: while frames keep coming the effect eases toward it
     * (old waterfall rows keep their look); when paused the last frame is re-shaped at once.
     */
    private void applyEnhanceSuppress() {
        if (pausedByUser) {
            enhSuppressEff = enhanceOn ? enhSuppressDb : 0f;
            reshapeAndShow();
        }
        updateEnhanceButton();
        persist();
    }

    /** 峰谷增强 on/off. Turning off lets the effect fade out over the next frames. */
    private void setEnhance(boolean on) {
        if (on == enhanceOn) return;
        enhanceOn = on;
        if (pausedByUser) {
            // no frames are coming while paused: apply / drop the effect at once
            enhSuppressEff = enhanceOn ? enhSuppressDb : 0f;
            reshapeAndShow();
        }
        updateEnhanceButton();
        persist();
        spectrumView.invalidate();
    }

    /**
     * 主界面“去杂音”按钮: cycles the strength 关 → 弱 → 中 → 强 → 关.
     * With a custom window set in Settings the button just switches it on and off.
     */
    private void cycleNoise() {
        if (noiseStrength == 0) {
            if (NoiseSuppressor.presetFor(noiseWindowSec) < 0) {
                setNoiseOn(true); // custom window from Settings: keep it, just switch on
            } else {
                noiseWindowSec = (float) NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_WEAK];
                setNoiseOn(true);
            }
        } else {
            int cur = NoiseSuppressor.presetFor(noiseWindowSec);
            if (cur == NoiseSuppressor.PRESET_WEAK) {
                noiseWindowSec = (float) NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_MEDIUM];
                applyNoiseWindow();
            } else if (cur == NoiseSuppressor.PRESET_MEDIUM) {
                noiseWindowSec = (float) NoiseSuppressor.PRESET_WINDOW_SECONDS[NoiseSuppressor.PRESET_STRONG];
                applyNoiseWindow();
            } else {
                setNoiseOn(false); // strongest preset or custom -> off
            }
        }
    }

    /** 去杂音 on/off. */
    private void setNoiseOn(boolean on) {
        noiseStrength = on ? 1 : 0;
        if (engine != null) {
            engine.setNoiseStrength(noiseStrength);
            if (noiseStrength != 0) engine.setNoiseWindow(noiseWindowSec);
        }
        applyNoiseWindow();
    }

    /** Pushes the current window (and the matching waterfall 过滤区间 band) to the UI/engine. */
    private void applyNoiseWindow() {
        if (engine != null) engine.setNoiseWindow(noiseWindowSec);
        int sr = sampleRate > 0 ? sampleRate : 48000;
        waterfallView.setFilterZone(
                NoiseSuppressor.depthForStrength(noiseStrength, sr,
                        SpectrumEngine.hopSamples(transformMs, sr), noiseWindowSec));
        updateNoiseButton();
        persist();
    }

    /** Applies the 瀑布图高度 setting to the spectrum / waterfall split weights. */
    private void applyWaterfallRatio() {
        if (spectrumLp == null || waterfallLp == null) return;
        spectrumLp.weight = 100f - waterfallPct;
        waterfallLp.weight = waterfallPct;
        spectrumView.setLayoutParams(spectrumLp);
        waterfallView.setLayoutParams(waterfallLp);
    }

    private void updateDbBottomButton() {
        String preset = DbFloor.presetName(dbBottom);
        btnDbBottom.setText(Str.s("动态范围:") + (preset != null ? preset : Str.s("自定义")));
        // accent = non-default: the default range 大（110 dB） stays plain, like 关 on the other two
        btnDbBottom.setTextColor(DbFloor.presetFor(dbBottom) == DbFloor.PRESET_LARGE ? pal.text : pal.accent);
    }

    /** Applies a new display floor (动态范围): live spectrum uses it at once, old waterfall rows keep their colours. */
    private void applyDbBottom(float value) {
        float next = DbFloor.clamp(value);
        if (next == dbBottom) return;
        dbBottom = next;
        spectrumView.setDbRange(DB_TOP, dbBottom);
        // rows already recorded keep their original colours; only new rows use the new floor
        waterfallView.setDbRange(DB_TOP, dbBottom);
        updateDbBottomButton();
        persist();
        if (hasData && uiDb != null) reshapeAndShow(); // 峰谷增强的谷底截断跟着新下限走
        afterMaskChanged();
    }

    /** Cycles the presets from the default down: 大 (110 dB) → 中 (90 dB) → 小 (70 dB). */
    private void cycleDbBottom() {
        applyDbBottom(DbFloor.next(dbBottom));
    }

    // ------------------------------------------------------------------ saved records (保存)

    /** Builds a record from what is currently on screen. Call on the UI thread. */
    public Snapshot captureSnapshot(String rawName) {
        long now = System.currentTimeMillis();
        Snapshot s = new Snapshot();
        s.name = Snapshot.cleanName(rawName, now);
        s.createdMs = now;
        s.sampleRate = sampleRate > 0 ? sampleRate : 48000;
        s.fftSize = fftSize > 0 ? fftSize : 4096;
        // the filtered (de-noised) spectrum, unshaped: 峰谷增强 is re-applied when the record is
        // viewed; must copy, buffers are reused
        s.spec = uiDb.clone();
        s.bins = s.spec.length;
        s.dbTop = DB_TOP;
        s.dbBottom = dbBottom;
        s.log = axis.isLog();
        s.rangeLo = rangeLo;
        s.rangeHi = rangeHi;
        s.nyquist = axis.getNyquist();
        s.zoomed = axis.isZoomed();
        s.visLo = axis.getLowFreq();
        s.visHi = axis.getHighFreq();
        s.lowCutHz = mask.lowCutHz;
        s.bands = mask.serialize();
        s.enhance = enhanceOn;
        s.enhSuppressDb = enhanceOn ? enhSuppressDb : 0f;
        s.showPeaks = showPeaks;
        s.peakUnit = peakUnit;
        s.peakDb = peakDb;
        s.noiseOn = noiseStrength > 0;
        s.noiseWindowSec = noiseWindowSec;
        s.peaks = new ArrayList<>(peaks);
        return s;
    }

    /** 「保存」: save the current spectrum under an editable (time by default) name, list records. */
    private void showRecordsDialog() {
        recordsDialog.show();
    }

    @Override
    public void onOpenSnapshot(String id) {
        Intent it = new Intent(this, SnapshotActivity.class);
        it.putExtra(SnapshotActivity.EXTRA_ID, id);
        startActivity(it);
    }

    private void showMaskDialog() {
        MaskDialog.show(this, pal, new MaskDialog.Host() {
            @Override
            public FrequencyMask mask() {
                return mask;
            }

            @Override
            public double sampleRate() {
                return MainActivity.this.sampleRate;
            }

            @Override
            public void onChanged() {
                persist();
                afterMaskChanged();
            }
        });
    }

    private void showSettingsDialog() {
        SettingsDialog.State cur = new SettingsDialog.State();
        cur.lang = lang;
        cur.styleIndex = styleIndex;
        cur.curveFill = curveFill;
        cur.curveStroke = curveStroke;
        cur.bgRgb = bgRgb;
        cur.curveRgb = curveRgb;
        cur.buttonRgb = buttonRgb;
        cur.textRgb = textRgb;
        cur.peakRgb = peakRgb;
        cur.waterfallRgb = waterfallRgb;
        cur.compassCenterRgb = compassCenterRgb;
        cur.gridLevel = gridLevel;
        cur.axisLevel = axisLevel;
        cur.waterfallPct = waterfallPct;
        cur.windowType = windowType;
        cur.smoothAlpha = smoothAlpha;
        cur.subtractDc = subtractDc;
        cur.transformMs = transformMs;
        cur.log = axis.isLog();
        cur.logTickMode = logTickMode;
        cur.logSubdivide12 = logSubdivide12;
        cur.rangeLo = rangeLo;
        cur.rangeHi = rangeHi;
        cur.nyquist = (sampleRate > 0 ? sampleRate : 48000) / 2.0;
        cur.dbBottom = dbBottom;
        cur.noiseOn = noiseStrength > 0;
        cur.noiseWindowSec = noiseWindowSec;
        cur.enhanceOn = enhanceOn;
        cur.enhSuppressDb = enhSuppressDb;
        cur.fftSize = fftSize;
        cur.showPeaks = showPeaks;
        cur.peakUnit = peakUnit;
        cur.peakDb = peakDb;
        cur.peakCount = peakCount;
        cur.compassOn = compassOn;
        cur.compassAngle = compassAngle;
        cur.lowCutHz = mask.lowCutHz;
        SettingsDialog.show(this, cur, new SettingsDialog.Listener() {
            @Override
            public void onSettingsApplied(SettingsDialog.State values) {
                applySettings(values);
            }

            @Override
            public void onOpenMaskList() {
                showMaskDialog();
            }

            @Override
            public void onOpenRecords() {
                showRecordsDialog();
            }

            @Override
            public void onSwitchLanguage() {
                lang = 1 - lang;
                Str.setEnglish(lang == 1);
                persist();
                recreate();
            }
        });
    }

    /** Applies the validated result of the 设置 dialog. */
    private void applySettings(SettingsDialog.State v) {
        boolean fftChanged = v.fftSize != fftSize;
        boolean logChanged = v.log != axis.isLog();
        if (logChanged) axis.setLog(v.log);
        boolean rangeChanged = v.rangeLo != rangeLo || v.rangeHi != rangeHi;
        if (rangeChanged || logChanged) {
            rangeLo = v.rangeLo;
            rangeHi = v.rangeHi;
            axis.setRange(rangeLo, rangeHi);
            waterfallView.clear();
            spectrumView.invalidate();
        }
        fftSize = v.fftSize;
        boolean noiseWindowChanged = v.noiseWindowSec != noiseWindowSec;
        noiseWindowSec = v.noiseWindowSec;
        if (v.noiseOn != (noiseStrength > 0)) {
            setNoiseOn(v.noiseOn);
        } else if (noiseWindowChanged) {
            applyNoiseWindow();
        }
        boolean transformChanged = v.transformMs != transformMs;
        windowType = SpectrumCore.clampWindowType(v.windowType);
        smoothAlpha = SpectrumEngine.clampSmoothAlpha(v.smoothAlpha);
        subtractDc = v.subtractDc;
        transformMs = SpectrumEngine.clampTransformMs(v.transformMs);
        if (engine != null) {
            engine.setWindowType(windowType);
            engine.setSmoothAlpha(smoothAlpha);
            engine.setSubtractDc(subtractDc);
            engine.setTransformMs(transformMs);
        }
        if (transformChanged) applyNoiseWindow(); // 过滤区间按新的帧间隔重新计算
        int newWaterfallPct = WaterfallView.clampHeightPct(v.waterfallPct);
        if (newWaterfallPct != waterfallPct) {
            waterfallPct = newWaterfallPct;
            applyWaterfallRatio();
        }
        if (v.compassOn != compassOn) {
            compassOn = v.compassOn;
            compassRow.setVisibility(compassOn ? View.VISIBLE : View.GONE);
            if (compassOn) compass.start(); else compass.stop();
        }
        if (v.compassAngle != compassAngle) {
            compassAngle = v.compassAngle;
            compassView.setAngleLabels(compassAngle);
        }
        showPeaks = v.showPeaks;
        spectrumView.setShowPeaks(showPeaks);
        peakUnit = v.peakUnit;
        spectrumView.setShowPeakUnit(peakUnit);
        peakDb = v.peakDb;
        spectrumView.setShowPeakDb(peakDb);
        boolean peakCountChanged = v.peakCount != peakCount;
        peakCount = PeakStabilizer.clampCount(v.peakCount);
        logTickMode = v.logTickMode;
        spectrumView.setLogTickMode(logTickMode);
        logSubdivide12 = v.logSubdivide12;
        spectrumView.setLogSubdivide12(logSubdivide12);
        spectrumView.invalidate();
        boolean styleChanged = v.styleIndex != styleIndex;
        styleIndex = v.styleIndex;
        boolean styleDetailChanged = v.curveFill != curveFill || v.curveStroke != curveStroke
                || v.bgRgb != bgRgb || v.curveRgb != curveRgb || v.buttonRgb != buttonRgb
                || v.textRgb != textRgb || v.peakRgb != peakRgb || v.waterfallRgb != waterfallRgb
                || v.compassCenterRgb != compassCenterRgb || v.gridLevel != gridLevel
                || v.axisLevel != axisLevel;
        curveFill = v.curveFill;
        curveStroke = v.curveStroke;
        bgRgb = v.bgRgb;
        curveRgb = v.curveRgb;
        buttonRgb = v.buttonRgb;
        textRgb = v.textRgb;
        peakRgb = v.peakRgb;
        waterfallRgb = v.waterfallRgb;
        compassCenterRgb = v.compassCenterRgb;
        gridLevel = v.gridLevel;
        axisLevel = v.axisLevel;
        boolean lowCutChanged = v.lowCutHz != mask.lowCutHz;
        if (lowCutChanged) mask.lowCutHz = v.lowCutHz;
        boolean enhanceOnChanged = v.enhanceOn != enhanceOn;
        boolean suppressChanged = v.enhSuppressDb != enhSuppressDb;
        enhSuppressDb = v.enhSuppressDb;
        if (enhanceOnChanged) setEnhance(v.enhanceOn);
        if (suppressChanged) applyEnhanceSuppress();
        persist();
        if ((peakCountChanged || rangeChanged || logChanged) && hasData && dispDb != null) {
            refreshPeaksAndInfo(true);
        }
        if (v.dbBottom != dbBottom) applyDbBottom(v.dbBottom);
        if (lowCutChanged) afterMaskChanged();
        if (styleChanged || styleDetailChanged) {
            // palette and custom style details are read once when views are built -> rebuild the activity
            Style.setIndex(styleIndex);
            Style.setCurveFill(curveFill);
            Style.setCurveStroke(curveStroke);
            Style.setBgRgb(bgRgb);
            Style.setCurveRgb(curveRgb);
            Style.setButtonRgb(buttonRgb);
            Style.setTextRgb(textRgb);
            Style.setPeakRgb(peakRgb);
            Style.setWaterfallRgb(waterfallRgb);
            Style.setCompassCenterRgb(compassCenterRgb);
            Style.setGridLevel(gridLevel);
            Style.setAxisLevel(axisLevel);
            recreate();
        } else if (fftChanged) {
            stopEngine();
            if (!pausedByUser) startEngine();
        }
    }
}
