package com.rois.spectroid;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;

/**
 * Captures microphone audio with AudioRecord, runs an FFT every hop samples and delivers dB
 * spectra to a listener (called on the audio thread).
 *
 * <p>Processing chain per transform: optional DC removal (去除直流), window function (窗函数),
 * FFT → dB ({@link SpectrumCore}), optional exponential smoothing (指数平滑系数), optional noise
 * suppression (去杂音). The transform interval (目标变换间隔) sets the hop in samples and is
 * independent of the FFT size: a shorter interval overlaps more, a longer one leaves gaps
 * between the blocks.</p>
 */
public final class SpectrumEngine {
    private static final String TAG = "SpectrumEngine";

    /** 目标变换间隔: milliseconds between two transforms (设置). */
    public static final float DEFAULT_TRANSFORM_MS = 20f;
    public static final float MIN_TRANSFORM_MS = 5f;
    public static final float MAX_TRANSFORM_MS = 500f;
    /** 指数平滑系数 α: weight of the new frame; 1 = smoothing off. */
    public static final float DEFAULT_SMOOTH_ALPHA = 0.30f;
    public static final float MIN_SMOOTH_ALPHA = 0.05f;
    public static final float MAX_SMOOTH_ALPHA = 1.0f;

    public interface Listener {
        /**
         * @param rawDb   dBFS amplitude per bin before noise suppression (same buffer as db when off)
         * @param db      dBFS amplitude per bin after noise suppression; fftSize/2+1 entries.
         *                Reused buffers: copy if kept.
         * @param sampleRate actual capture sample rate
         */
        void onSpectrum(float[] rawDb, float[] db, int sampleRate, int fftSize, long timeMs);
    }

    public interface ErrorListener {
        void onAudioError(String message);
    }

    private final int fftSize;
    private final Listener listener;
    private final ErrorListener errorListener;

    private volatile boolean running;
    private volatile int noiseStrength; // 0 off, 1 on
    private volatile double noiseWindowSec; // filter window length (过滤区间), seconds
    private volatile int windowType = SpectrumCore.WIN_HANN;
    private volatile float smoothAlpha = DEFAULT_SMOOTH_ALPHA;
    private volatile boolean subtractDc = true;
    private volatile float transformMs = DEFAULT_TRANSFORM_MS;
    private AudioRecord record;
    private Thread thread;
    private volatile int actualSampleRate;

    public SpectrumEngine(int fftSize, int noiseStrength, double noiseWindowSec,
                          Listener listener, ErrorListener errorListener) {
        this.fftSize = fftSize;
        this.noiseStrength = noiseStrength;
        this.noiseWindowSec = NoiseSuppressor.clampWindow(noiseWindowSec);
        this.listener = listener;
        this.errorListener = errorListener;
    }

    public void setNoiseStrength(int strength) {
        noiseStrength = strength;
    }

    public void setNoiseWindow(double seconds) {
        noiseWindowSec = NoiseSuppressor.clampWindow(seconds);
    }

    /** 窗函数: {@link SpectrumCore#WIN_HANN} .. {@link SpectrumCore#WIN_BLACKMAN_HARRIS}. */
    public void setWindowType(int type) {
        windowType = SpectrumCore.clampWindowType(type);
    }

    /** 指数平滑系数 α (0.05 – 1.00), 1 = off. */
    public void setSmoothAlpha(float alpha) {
        smoothAlpha = clampSmoothAlpha(alpha);
    }

    /** 去除直流: true = subtract the mean of every block before windowing. */
    public void setSubtractDc(boolean on) {
        subtractDc = on;
    }

    /** 目标变换间隔 (ms, 5 – 500). */
    public void setTransformMs(float ms) {
        transformMs = clampTransformMs(ms);
    }

    // ---- 变换间隔 / 平滑的取值与换算（设置界面与单元测试共用）----

    public static float clampTransformMs(float ms) {
        if (Float.isNaN(ms)) return DEFAULT_TRANSFORM_MS;
        if (ms < MIN_TRANSFORM_MS) return MIN_TRANSFORM_MS;
        if (ms > MAX_TRANSFORM_MS) return MAX_TRANSFORM_MS;
        return ms;
    }

    /** Samples between two transforms for the desired transform interval, at the given rate. */
    public static int hopSamples(float intervalMs, int sampleRate) {
        if (sampleRate <= 0) sampleRate = 48000;
        double hop = clampTransformMs(intervalMs) / 1000.0 * sampleRate;
        return Math.max(1, (int) Math.round(hop));
    }

    public static float clampSmoothAlpha(float alpha) {
        if (Float.isNaN(alpha)) return DEFAULT_SMOOTH_ALPHA;
        if (alpha < MIN_SMOOTH_ALPHA) return MIN_SMOOTH_ALPHA;
        if (alpha > MAX_SMOOTH_ALPHA) return MAX_SMOOTH_ALPHA;
        return alpha;
    }

    /** One step of exponential smoothing: α × new frame + (1 − α) × previous value. */
    public static float smoothStep(float prev, float cur, float alpha) {
        return prev + alpha * (cur - prev);
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::run, "SpectrumEngine");
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    public synchronized void stop() {
        if (!running && thread == null) return;
        running = false;
        AudioRecord r = record;
        if (r != null) {
            try {
                r.stop();
            } catch (Exception ignored) {
            }
        }
        Thread t = thread;
        thread = null;
        if (t != null) {
            try {
                t.join(1000);
            } catch (InterruptedException ignored) {
            }
        }
        if (r != null) {
            try {
                r.release();
            } catch (Exception ignored) {
            }
        }
        record = null;
    }

    @SuppressLint("MissingPermission")
    private AudioRecord openRecord() {
        int[] rates = {48000, 44100};
        int[] sources = {
                MediaRecorder.AudioSource.UNPROCESSED,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
        };
        for (int rate : rates) {
            for (int source : sources) {
                try {
                    int minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT);
                    if (minBuf <= 0) continue;
                    int need = Math.max(fftSize, hopSamples(transformMs, rate));
                    int bufBytes = Math.max(minBuf, need * 2 * 2);
                    AudioRecord r = new AudioRecord.Builder()
                            .setAudioSource(source)
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(rate)
                                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                                    .build())
                            .setBufferSizeInBytes(bufBytes)
                            .build();
                    if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                        r.release();
                        continue;
                    }
                    int sr = r.getSampleRate();
                    if (sr <= 0) sr = rate;
                    actualSampleRate = sr;
                    return r;
                } catch (Exception e) {
                    Log.w(TAG, "open failed: " + rate + " src=" + source + " " + e);
                }
            }
        }
        return null;
    }

    @SuppressLint("MissingPermission")
    private void run() {
        AudioRecord r = openRecord();
        if (r == null) {
            running = false;
            if (errorListener != null) errorListener.onAudioError(Str.s("无法打开麦克风"));
            return;
        }
        record = r;
        if (!running) {
            r.release();
            record = null;
            return;
        }
        int rate = actualSampleRate;
        int hop = hopSamples(transformMs, rate);
        int appliedWindow = SpectrumCore.clampWindowType(windowType);
        SpectrumCore core = new SpectrumCore(fftSize, appliedWindow);
        int bins = core.bins();
        float[] curDb = new float[bins];    // spectrum of the newest block
        float[] rawDb = new float[bins];    // after smoothing, before noise suppression
        float[] smoothDb = new float[bins]; // exponential smoothing state
        boolean smoothPrimed = false;
        float[] outDb = new float[bins];
        short[] ring = new short[fftSize];
        short[] ordered = new short[fftSize];
        short[] chunk = new short[hop];
        int writePos = 0;   // next position in ring
        int filled = 0;
        int appliedDepth = -1; // forces the suppressor to be (re)built on the first loop
        NoiseSuppressor suppressor = null;

        try {
            r.startRecording();
            if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                if (errorListener != null) errorListener.onAudioError(Str.s("麦克风启动失败"));
                return;
            }
            while (running) {
                // pick up 窗函数 changes: rebuild the transform core with the new window
                int w = SpectrumCore.clampWindowType(windowType);
                if (w != appliedWindow) {
                    appliedWindow = w;
                    core = new SpectrumCore(fftSize, w);
                }
                // pick up 目标变换间隔 changes: resize the read chunk
                int wantHop = hopSamples(transformMs, rate);
                if (wantHop != hop) {
                    hop = wantHop;
                    chunk = new short[hop];
                }
                // pick up noise-suppression on/off and window-length changes
                int wantDepth = NoiseSuppressor.depthForStrength(noiseStrength > 0 ? 1 : 0, rate, hop,
                        noiseWindowSec);
                if (wantDepth != appliedDepth) {
                    appliedDepth = wantDepth;
                    suppressor = wantDepth > 0 ? new NoiseSuppressor(wantDepth, bins) : null;
                }
                int read = r.read(chunk, 0, hop);
                if (read <= 0) {
                    if (!running) break;
                    if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                        if (errorListener != null) errorListener.onAudioError(Str.s("读取音频失败"));
                        break;
                    }
                    continue;
                }
                // append chunk to ring
                for (int i = 0; i < read; i++) {
                    ring[writePos] = chunk[i];
                    writePos++;
                    if (writePos == fftSize) writePos = 0;
                }
                filled = Math.min(fftSize, filled + read);
                if (filled < fftSize) continue;
                // linearize oldest -> newest
                int idx = writePos;
                for (int i = 0; i < fftSize; i++) {
                    ordered[i] = ring[idx];
                    idx++;
                    if (idx == fftSize) idx = 0;
                }
                core.compute(ordered, 0, curDb, subtractDc);
                // 指数平滑: rawDb = α × current + (1 − α) × previous; α = 1 copies the frame as is
                float alpha = clampSmoothAlpha(smoothAlpha);
                if (alpha >= 1f) {
                    System.arraycopy(curDb, 0, rawDb, 0, bins);
                    smoothPrimed = false;
                } else {
                    if (!smoothPrimed) {
                        System.arraycopy(curDb, 0, smoothDb, 0, bins);
                        smoothPrimed = true;
                    } else {
                        for (int i = 0; i < bins; i++) {
                            smoothDb[i] = smoothStep(smoothDb[i], curDb[i], alpha);
                        }
                    }
                    System.arraycopy(smoothDb, 0, rawDb, 0, bins);
                }
                float[] result;
                if (suppressor != null) {
                    suppressor.process(rawDb, outDb);
                    result = outDb;
                } else {
                    result = rawDb;
                }
                listener.onSpectrum(rawDb, result, rate, fftSize, System.currentTimeMillis());
            }
        } catch (Exception e) {
            Log.w(TAG, "audio loop error", e);
            if (running && errorListener != null) {
                errorListener.onAudioError(Str.s("音频采集中断"));
            }
        } finally {
            try {
                r.stop();
            } catch (Exception ignored) {
            }
            r.release();
            if (record == r) record = null;
        }
    }
}
