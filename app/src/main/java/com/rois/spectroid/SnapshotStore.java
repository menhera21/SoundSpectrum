package com.rois.spectroid;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stores saved measurements ({@link Snapshot}) as small binary files in one directory
 * (app-private {@code files/snapshots}). One file per record; metadata comes first so
 * {@link #list()} can read all records quickly without loading the spectrum arrays.
 */
public final class SnapshotStore {
    /** Sub-directory of the app's private files directory that holds the records. */
    public static final String DIR_NAME = "snapshots";
    private static final int MAGIC = 0x53504E31; // "SPN1"
    private static final int VERSION = 5; // v2: + enhSuppressDb; v3: + peakUnit; v4: + peakDb; v5: + recorded frames
    private static final String EXT = ".snap";
    private static final int MAX_PEAKS = 512;
    private static final int MAX_TONES = 24; // legacy tone list of older records (no longer written)
    private static final int MAX_BINS = 1 << 16;
    private static final int MAX_FRAMES = 20000;

    private final File dir;
    private int idCounter;

    public SnapshotStore(File dir) {
        this.dir = dir;
    }

    // ------------------------------------------------------------------ public API

    /** All records, newest first. Only headers are read; {@code spec} is left null. */
    public List<Snapshot> list() {
        List<Snapshot> out = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName();
            if (!n.endsWith(EXT)) continue;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
                Snapshot s = read(in, false);
                s.id = n.substring(0, n.length() - EXT.length());
                out.add(s);
            } catch (IOException | RuntimeException e) {
                // unreadable / foreign file: ignore it rather than break the list
            }
        }
        Collections.sort(out, (a, b) -> {
            int c = Long.compare(b.createdMs, a.createdMs);
            return c != 0 ? c : b.id.compareTo(a.id);
        });
        return out;
    }

    /** Full record including the spectrum data, or null if missing / unreadable. */
    public Snapshot load(String id) {
        File f = fileFor(id);
        if (f == null || !f.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            Snapshot s = read(in, true);
            s.id = id;
            return s;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Writes a new record and returns it with its assigned {@link Snapshot#id}, or null on failure. */
    public Snapshot save(Snapshot s) {
        if (s == null) return null;
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        String id;
        File f;
        do {
            id = Long.toString(System.currentTimeMillis(), 36) + "-" + Integer.toString(idCounter++, 36);
            f = fileFor(id);
        } while (f == null || f.exists());
        s.id = id;
        return writeAtomically(f, s) ? s : null;
    }

    /** Changes the project name of a record; returns the updated record or null on failure. */
    public Snapshot rename(String id, String newName) {
        Snapshot s = load(id);
        if (s == null) return null;
        File f = fileFor(id);
        if (f == null) return null;
        s.name = newName;
        return writeAtomically(f, s) ? s : null;
    }

    public boolean delete(String id) {
        File f = fileFor(id);
        return f != null && f.isFile() && f.delete();
    }

    // ------------------------------------------------------------------ io

    private File fileFor(String id) {
        if (id == null || id.isEmpty() || id.length() > 64) return null;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-';
            if (!ok) return null;
        }
        return new File(dir, id + EXT);
    }

    private boolean writeAtomically(File target, Snapshot s) {
        File tmp = new File(dir, target.getName() + ".tmp");
        try (FileOutputStream fo = new FileOutputStream(tmp)) {
            write(fo, s);
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(target)) {
            if (target.exists()) target.delete();
            if (!tmp.renameTo(target)) {
                tmp.delete();
                return false;
            }
        }
        return true;
    }

    private static void write(FileOutputStream fo, Snapshot s) throws IOException {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(fo));
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeUTF(s.name == null ? "" : s.name);
        out.writeLong(s.createdMs);
        out.writeInt(s.sampleRate);
        out.writeInt(s.fftSize);
        out.writeInt(s.bins);
        out.writeFloat(s.dbTop);
        out.writeFloat(s.dbBottom);
        out.writeBoolean(s.log);
        out.writeFloat(s.rangeLo);
        out.writeFloat(s.rangeHi);
        out.writeDouble(s.nyquist);
        out.writeBoolean(s.zoomed);
        out.writeDouble(s.visLo);
        out.writeDouble(s.visHi);
        out.writeFloat(s.lowCutHz);
        out.writeUTF(s.bands == null ? "" : s.bands);
        out.writeBoolean(s.enhance);
        out.writeFloat(s.enhSuppressDb);
        out.writeBoolean(s.showPeaks);
        out.writeBoolean(s.peakUnit);
        out.writeBoolean(s.peakDb);
        out.writeBoolean(s.noiseOn);
        out.writeFloat(s.noiseWindowSec);
        out.writeInt(s.recordMs);
        List<PeakFinder.Peak> pk = s.peaks;
        out.writeInt(pk.size());
        for (PeakFinder.Peak p : pk) {
            out.writeFloat(p.freq);
            out.writeFloat(p.db);
            out.writeInt(p.bin);
        }
        int tn = s.toneCount();
        out.writeInt(tn);
        for (int i = 0; i < tn; i++) {
            out.writeFloat(s.toneFreq[i]);
            out.writeFloat(s.toneDb[i]);
        }
        out.writeInt(s.spec.length);
        for (int i = 0; i < s.spec.length; i++) out.writeFloat(s.spec[i]);
        // recorded frames (quantized to 0.01 dB shorts to keep recordings small)
        float[][] frames = s.frames != null ? s.frames : new float[0][];
        int[] times = s.frameTimesMs != null ? s.frameTimesMs : new int[0];
        boolean framesValid = frames.length > 0 && frames.length <= MAX_FRAMES
                && frames.length == times.length;
        if (framesValid) {
            for (int f = 0; f < frames.length && framesValid; f++) {
                framesValid = frames[f] != null && frames[f].length == s.spec.length;
            }
        }
        int frameCount = framesValid ? frames.length : 0;
        out.writeInt(frameCount);
        for (int f = 0; f < frameCount; f++) {
            out.writeInt(times[f]);
            float[] frame = frames[f];
            for (int i = 0; i < frame.length; i++) {
                out.writeShort(encodeDb(frame[i]));
            }
        }
        out.flush();
    }

    private static Snapshot read(DataInputStream in, boolean withData) throws IOException {
        if (in.readInt() != MAGIC) throw new IOException("not a snapshot file");
        int ver = in.readInt();
        if (ver < 1 || ver > VERSION) throw new IOException("unsupported snapshot version " + ver);
        Snapshot s = new Snapshot();
        s.name = in.readUTF();
        s.createdMs = in.readLong();
        s.sampleRate = in.readInt();
        s.fftSize = in.readInt();
        s.bins = in.readInt();
        s.dbTop = in.readFloat();
        s.dbBottom = in.readFloat();
        s.log = in.readBoolean();
        s.rangeLo = in.readFloat();
        s.rangeHi = in.readFloat();
        s.nyquist = in.readDouble();
        s.zoomed = in.readBoolean();
        s.visLo = in.readDouble();
        s.visHi = in.readDouble();
        s.lowCutHz = in.readFloat();
        s.bands = in.readUTF();
        s.enhance = in.readBoolean();
        if (ver >= 2) s.enhSuppressDb = PeakValley.clamp(in.readFloat());
        else s.enhSuppressDb = 0f; // v1 records: no 峰谷增强 existed
        s.showPeaks = in.readBoolean();
        if (ver >= 3) s.peakUnit = in.readBoolean();
        else s.peakUnit = false; // older records: labels had no unit toggle (frequency only)
        if (ver >= 4) s.peakDb = in.readBoolean();
        else s.peakDb = false; // older records: labels never showed the dB level
        s.noiseOn = in.readBoolean();
        s.noiseWindowSec = in.readFloat();
        if (ver >= 5) s.recordMs = in.readInt();
        int np = in.readInt();
        if (np < 0 || np > MAX_PEAKS) throw new IOException("bad peak count");
        List<PeakFinder.Peak> peaks = new ArrayList<>(np);
        for (int i = 0; i < np; i++) {
            float freq = in.readFloat();
            float db = in.readFloat();
            int bin = in.readInt();
            peaks.add(new PeakFinder.Peak(freq, db, bin));
        }
        s.peaks = peaks;
        int nt = in.readInt();
        if (nt < 0 || nt > MAX_TONES) throw new IOException("bad tone count");
        float[] tf = new float[nt];
        float[] td = new float[nt];
        for (int i = 0; i < nt; i++) {
            tf[i] = in.readFloat();
            td[i] = in.readFloat();
        }
        s.toneFreq = tf;
        s.toneDb = td;
        int ns = in.readInt();
        if (ns <= 0 || ns > MAX_BINS) throw new IOException("bad spectrum length");
        if (withData) {
            float[] spec = new float[ns];
            for (int i = 0; i < ns; i++) spec[i] = in.readFloat();
            s.spec = spec;
            if (ver >= 5) {
                int nf = in.readInt();
                if (nf < 0 || nf > MAX_FRAMES) throw new IOException("bad frame count");
                if (nf > 0) {
                    float[][] frames = new float[nf][];
                    int[] times = new int[nf];
                    for (int f = 0; f < nf; f++) {
                        times[f] = in.readInt();
                        float[] frame = new float[ns];
                        for (int i = 0; i < ns; i++) frame[i] = decodeDb(in.readShort());
                        frames[f] = frame;
                    }
                    s.frames = frames;
                    s.frameTimesMs = times;
                }
            }
        }
        return s;
    }

    /** Quantizes a dB value to a short with 0.01 dB steps (covers −327.68 … +327.67 dB). */
    private static short encodeDb(float db) {
        if (Float.isNaN(db)) return 0;
        long q = Math.round(db * 100.0);
        if (q < Short.MIN_VALUE) q = Short.MIN_VALUE;
        if (q > Short.MAX_VALUE) q = Short.MAX_VALUE;
        return (short) q;
    }

    private static float decodeDb(short q) {
        return q / 100f;
    }
}
