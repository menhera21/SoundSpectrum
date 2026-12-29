package com.rois.spectroid;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * In-app viewer for a saved measurement ({@link Snapshot}): redraws the saved spectrum with the
 * same look, axis range, masks and 峰谷增强 setting as when it was captured; for recorded
 * processes it also replays the waterfall/curve with a play button and seek bar.
 */
public class SnapshotActivity extends Activity {
    public static final String EXTRA_ID = "id";

    private Style.Palette pal;
    private float density;
    private SnapshotStore store;
    private Snapshot snap;
    private FreqAxis axis;
    private FrequencyMask mask;

    private SpectrumView spectrumView;
    private WaterfallView waterfallView;
    private TextView titleView;
    private Button btnPlay;
    private SeekBar seekPlay;
    private TextView timeView;

    // ---- playback of recorded frames ----
    private boolean hasFrames;
    private boolean playing;
    private int playBaseMs;
    private long playStartUptime;
    private int playFrameIdx = -1;
    private int wfFed = -1;
    private boolean updatingSeek;
    private float[] playBuf;
    private final Handler playHandler = new Handler(Looper.getMainLooper());
    private final Runnable playTick = new Runnable() {
        @Override
        public void run() {
            if (!playing) return;
            int elapsed = playBaseMs + (int) (SystemClock.uptimeMillis() - playStartUptime);
            if (elapsed >= snap.recordMs) {
                showAt(snap.recordMs);
                playBaseMs = snap.recordMs;
                playing = false;
                if (btnPlay != null) btnPlay.setText(Str.s("播放"));
                return;
            }
            showAt(elapsed);
            playHandler.postDelayed(this, 20);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Str.load(getSharedPreferences("spectroid_prefs", MODE_PRIVATE));
        Style.load(getSharedPreferences("spectroid_prefs", MODE_PRIVATE));
        pal = Style.get();
        getWindow().setStatusBarColor(pal.bg);
        getWindow().setNavigationBarColor(pal.panel);
        density = getResources().getDisplayMetrics().density;
        store = new SnapshotStore(new File(getFilesDir(), SnapshotStore.DIR_NAME));
        snap = store.load(getIntent().getStringExtra(EXTRA_ID));
        if (snap == null) {
            Toast.makeText(this, Str.s("记录不存在或已损坏"), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        hasFrames = snap.hasFrames();
        setContentView(buildUi());
        bind();
    }

    private ViewGroup buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(pal.bg);

        // ---- header: back + name ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(pal.panel);
        header.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        Button back = Ui.button(this, Str.s("← 返回"), 10, 5);
        back.setOnClickListener(v -> finish());
        header.addView(back);
        titleView = Ui.label(this, snap.name, 15f, pal.text);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 10);
        tlp.rightMargin = Ui.dp(this, 6);
        header.addView(titleView, tlp);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- the saved spectrum (+ waterfall for recorded processes) ----
        LinearLayout plots = new LinearLayout(this);
        plots.setOrientation(LinearLayout.VERTICAL);
        spectrumView = new SpectrumView(this);
        plots.addView(spectrumView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, hasFrames ? 1.6f : 1f));
        if (hasFrames) {
            waterfallView = new WaterfallView(this);
            plots.addView(waterfallView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        root.addView(plots, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- bottom: playback controls (recorded process only) ----
        if (hasFrames) {
            LinearLayout bottom = new LinearLayout(this);
            bottom.setOrientation(LinearLayout.VERTICAL);
            bottom.setBackgroundColor(pal.panel);
            bottom.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 8));
            LinearLayout playRow = new LinearLayout(this);
            playRow.setOrientation(LinearLayout.HORIZONTAL);
            playRow.setGravity(Gravity.CENTER_VERTICAL);
            btnPlay = Ui.button(this, Str.s("播放"), 10, 5);
            btnPlay.setOnClickListener(v -> togglePlay());
            playRow.addView(btnPlay);
            seekPlay = new SeekBar(this);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            slp.leftMargin = Ui.dp(this, 8);
            playRow.addView(seekPlay, slp);
            timeView = Ui.label(this, "", 11f, pal.textDim);
            LinearLayout.LayoutParams tlp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp2.leftMargin = Ui.dp(this, 8);
            playRow.addView(timeView, tlp2);
            bottom.addView(playRow);
            root.addView(bottom, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            seekPlay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser || updatingSeek) return;
                    pausePlayback();
                    playBaseMs = progress;
                    showAt(progress);
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
        }
        return root;
    }

    private void bind() {
        axis = new FreqAxis();
        axis.setLog(snap.log);
        axis.setRange(snap.rangeLo, snap.rangeHi);
        axis.setNyquist(snap.sampleRate / 2.0);
        if (snap.zoomed) axis.setRangeFreq(snap.visLo, snap.visHi);

        mask = new FrequencyMask();
        mask.lowCutHz = snap.lowCutHz;
        mask.deserialize(snap.bands);

        spectrumView.setAxis(axis);
        spectrumView.setMask(mask);
        spectrumView.setDbRange(snap.dbTop, snap.dbBottom);
        spectrumView.setShowPeaks(snap.showPeaks);
        spectrumView.setShowPeakUnit(snap.peakUnit);
        spectrumView.setShowPeakDb(snap.peakDb);
        spectrumView.setLogTickMode(getSharedPreferences("spectroid_prefs", MODE_PRIVATE)
                .getInt("logTicks", SpectrumView.LOG_TICKS_125));
        spectrumView.setLogSubdivide12(getSharedPreferences("spectroid_prefs", MODE_PRIVATE)
                .getBoolean("logSub12", true));
        // the saved spectrum is unshaped: re-apply 峰谷增强 at the saved 档位 when it was on
        if (hasFrames) {
            waterfallView.setAxis(axis);
            waterfallView.setMask(mask);
            waterfallView.setDbRange(snap.dbTop, snap.dbBottom);
            seekPlay.setMax(Math.max(1, snap.recordMs));
            playBaseMs = 0;
            // the waterfall needs its laid-out size before it can accept rows
            spectrumView.post(() -> showAt(playBaseMs));
        } else {
            float[] display = shapeFrame(snap.spec);
            spectrumView.setData(display, snap.binHz());
            spectrumView.setPeaks(snap.peaks);
        }
    }

    /** Applies the saved 峰谷增强 setting to one spectrum; returns {@code frame} itself when off. */
    private float[] shapeFrame(float[] frame) {
        if (frame == null || frame.length == 0) return frame;
        if (!snap.enhance || snap.enhSuppressDb <= 0f) return frame;
        if (playBuf == null || playBuf.length != frame.length) playBuf = new float[frame.length];
        PeakValley.shapeSpectrum(frame, frame.length, playBuf, snap.binHz(),
                snap.enhSuppressDb, snap.dbBottom);
        return playBuf;
    }

    /** Index of the recorded frame shown at {@code elapsedMs}: the newest frame not after it. */
    private int frameIndexAt(int elapsedMs) {
        int lo = 0, hi = snap.frames.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (snap.frameTimesMs[mid] <= elapsedMs) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    /** Shows the recorded process at {@code elapsedMs}: curve, peaks and waterfall playback. */
    private void showAt(int elapsedMs) {
        if (!hasFrames) return;
        elapsedMs = Math.max(0, Math.min(elapsedMs, snap.recordMs));
        int idx = frameIndexAt(elapsedMs);
        // waterfall: feed new frames forward, or rebuild from the start when seeking backwards
        if (idx > wfFed || wfFed < 0) {
            for (int i = (wfFed < 0 ? 0 : wfFed + 1); i <= idx; i++) {
                if (i == 0) {
                    waterfallView.clear();
                    waterfallView.markRecordStart();
                }
                float[] f = shapeFrame(snap.frames[i]);
                waterfallView.onSpectrum(f, f, snap.binHz());
                if (i == snap.frames.length - 1) waterfallView.markRecordEnd();
            }
            wfFed = idx;
        } else if (idx < wfFed) {
            wfFed = -1;
            showAt(elapsedMs);
            return;
        }
        float[] disp = shapeFrame(snap.frames[idx]);
        spectrumView.setData(disp, snap.binHz());
        if (snap.showPeaks) {
            int count = Math.max(1, snap.peaks.size());
            List<PeakFinder.Peak> ps = PeakFinder.find(disp, snap.binHz(), mask, snap.dbBottom,
                    axis.getLowFreq(), axis.getHighFreq(), count);
            spectrumView.setPeaks(ps);
        } else {
            spectrumView.setPeaks(Collections.<PeakFinder.Peak>emptyList());
        }
        spectrumView.invalidate();
        playFrameIdx = idx;
        if (!updatingSeek) {
            updatingSeek = true;
            seekPlay.setProgress(elapsedMs);
            updatingSeek = false;
        }
        timeView.setText(String.format(Locale.US, "%.1f / %.1f s",
                elapsedMs / 1000.0, snap.recordMs / 1000.0));
    }

    private void togglePlay() {
        if (playing) {
            pausePlayback();
        } else {
            startPlayback();
        }
    }

    private void startPlayback() {
        if (!hasFrames || playing) return;
        if (playBaseMs >= snap.recordMs) {
            playBaseMs = 0;
            wfFed = -1;
        }
        playing = true;
        btnPlay.setText(Str.s("暂停"));
        playStartUptime = SystemClock.uptimeMillis();
        playHandler.removeCallbacks(playTick);
        playHandler.post(playTick);
    }

    private void pausePlayback() {
        if (!playing) return;
        int elapsed = playBaseMs + (int) (SystemClock.uptimeMillis() - playStartUptime);
        playBaseMs = Math.max(0, Math.min(elapsed, snap.recordMs));
        playing = false;
        btnPlay.setText(Str.s("播放"));
        playHandler.removeCallbacks(playTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        pausePlayback();
    }
}
