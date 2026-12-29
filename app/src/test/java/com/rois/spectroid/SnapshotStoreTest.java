package com.rois.spectroid;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** 保存记录（Snapshot/SnapshotStore）单元测试。 */
public class SnapshotStoreTest {

    @Test
    public void snapshot_nameDefaultsToTimeAndIsSanitized() {
        long t = 1_700_000_000_000L;
        String def = Snapshot.defaultName(t);
        assertTrue(def.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));
        assertEquals(def, Snapshot.cleanName("   ", t));
        assertEquals(def, Snapshot.cleanName(null, t));
        assertEquals("客厅 50Hz 嗡嗡声", Snapshot.cleanName("  客厅 50Hz 嗡嗡声  ", t));
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 100; i++) longName.append('a');
        assertEquals(60, Snapshot.cleanName(longName.toString(), t).length());
    }

    @Test
    public void snapshotStore_saveListLoadRenameDelete() throws Exception {
        java.io.File dir = java.io.File.createTempFile("spectroid_snap", "test");
        assertTrue(dir.delete());
        assertTrue(dir.mkdirs());
        try {
            SnapshotStore store = new SnapshotStore(dir);
            assertTrue(store.list().isEmpty());
            assertNull(store.load("nope"));
            assertFalse(store.delete("../evil"));

            Snapshot a = new Snapshot();
            a.name = "first";
            a.createdMs = 1000L;
            a.sampleRate = 48000;
            a.fftSize = 4096;
            a.spec = new float[]{-80f, -55.5f, -90f, -100f};
            a.bins = a.spec.length;
            a.dbBottom = -120f;
            a.log = false;
            a.rangeLo = 20f;
            a.rangeHi = 1000f;
            a.nyquist = 24000;
            a.zoomed = true;
            a.visLo = 100;
            a.visHi = 300;
            a.lowCutHz = 50f;
            a.bands = "150.00,160.00";
            a.enhance = true;
            a.enhSuppressDb = 120f;
            a.showPeaks = false;
            a.peakUnit = true;
            a.peakDb = true;
            a.noiseOn = true;
            a.noiseWindowSec = 3f;
            a.peaks.add(new PeakFinder.Peak(183.1f, -80f, 15));
            a.toneFreq = new float[]{150f, 300f};
            a.toneDb = new float[]{-52f, -70f};

            Snapshot saved = store.save(a);
            assertNotNull(saved);
            assertNotNull(saved.id);

            Snapshot b = new Snapshot();
            b.name = "second";
            b.createdMs = 2000L;
            b.sampleRate = 44100;
            b.fftSize = 2048;
            b.spec = new float[]{-60f, -61f};
            b.bins = 2;
            assertNotNull(store.save(b));

            // listing: newest first, header only (no spectrum loaded)
            List<Snapshot> list = store.list();
            assertEquals(2, list.size());
            assertEquals("second", list.get(0).name);
            assertEquals("first", list.get(1).name);
            assertEquals(0, list.get(1).spec.length);
            assertEquals("FFT 4096 · 20–1000 Hz · 动态范围 110dB · 峰谷 高", list.get(1).summary());

            // full load restores every field
            Snapshot l = store.load(saved.id);
            assertNotNull(l);
            assertEquals("first", l.name);
            assertEquals(1000L, l.createdMs);
            assertEquals(48000, l.sampleRate);
            assertEquals(4096, l.fftSize);
            assertEquals(4, l.bins);
            assertEquals(-120f, l.dbBottom, 1e-6f);
            assertFalse(l.log);
            assertEquals(20f, l.rangeLo, 1e-6f);
            assertEquals(1000f, l.rangeHi, 1e-6f);
            assertTrue(l.zoomed);
            assertEquals(100.0, l.visLo, 1e-9);
            assertEquals(300.0, l.visHi, 1e-9);
            assertEquals(50f, l.lowCutHz, 1e-6f);
            assertEquals("150.00,160.00", l.bands);
            assertTrue(l.enhance);
            assertEquals(120f, l.enhSuppressDb, 1e-6f);
            assertFalse(l.showPeaks);
            assertTrue(l.peakUnit);
            assertTrue(l.peakDb);
            assertTrue(l.noiseOn);
            assertEquals(3f, l.noiseWindowSec, 1e-6f);
            assertEquals(1, l.peaks.size());
            assertEquals(183.1f, l.peaks.get(0).freq, 1e-3f);
            assertEquals(-80f, l.peaks.get(0).db, 1e-6f);
            assertEquals(15, l.peaks.get(0).bin);
            assertEquals(2, l.toneCount());
            assertEquals(300f, l.toneFreq[1], 1e-6f);
            assertEquals(-70f, l.toneDb[1], 1e-6f);
            assertEquals(4, l.spec.length);
            assertEquals(-55.5f, l.spec[1], 1e-6f);
            assertEquals(48000.0 / 4096, l.binHz(), 1e-9);

            // rename keeps all data, only the name changes
            Snapshot r = store.rename(saved.id, "客厅 150Hz");
            assertNotNull(r);
            assertEquals("客厅 150Hz", r.name);
            Snapshot l2 = store.load(saved.id);
            assertEquals("客厅 150Hz", l2.name);
            assertEquals(-55.5f, l2.spec[1], 1e-6f);
            assertEquals(2, store.list().size());

            // delete removes only that record
            assertTrue(store.delete(saved.id));
            assertNull(store.load(saved.id));
            assertFalse(store.delete(saved.id));
            List<Snapshot> after = store.list();
            assertEquals(1, after.size());
            assertEquals("second", after.get(0).name);

            // corrupt file is skipped by list() instead of breaking it
            java.io.File junk = new java.io.File(dir, "junk.snap");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(junk);
            fo.write(new byte[]{1, 2, 3, 4});
            fo.close();
            assertEquals(1, store.list().size());
        } finally {
            java.io.File[] files = dir.listFiles();
            if (files != null) for (java.io.File f : files) f.delete();
            dir.delete();
        }
    }

    @Test
    public void snapshotStore_recordingFramesRoundTrip() throws Exception {
        java.io.File dir = java.io.File.createTempFile("spectroid_rec", "test");
        assertTrue(dir.delete());
        assertTrue(dir.mkdirs());
        try {
            SnapshotStore store = new SnapshotStore(dir);
            Snapshot r = new Snapshot();
            r.name = "录制";
            r.createdMs = 5000L;
            r.sampleRate = 48000;
            r.fftSize = 4096;
            r.spec = new float[]{-80f, -55.5f, -90f};
            r.bins = 3;
            r.frames = new float[][]{
                    {-80f, -55.5f, -90f},
                    {-81.25f, -60.0f, -99.0f}
            };
            r.frameTimesMs = new int[]{0, 25};
            r.recordMs = 25;
            Snapshot saved = store.save(r);
            assertNotNull(saved);

            // header-only list knows the duration, no frames loaded
            List<Snapshot> list = store.list();
            assertEquals(1, list.size());
            assertEquals(25, list.get(0).recordMs);
            assertEquals(0, list.get(0).frames.length);
            assertTrue(list.get(0).summary().startsWith("录制 0.0 秒 · FFT 4096"));

            Snapshot l = store.load(saved.id);
            assertNotNull(l);
            assertTrue(l.hasFrames());
            assertEquals(25, l.recordMs);
            assertEquals(2, l.frames.length);
            assertEquals(0, l.frameTimesMs[0]);
            assertEquals(25, l.frameTimesMs[1]);
            assertEquals(-80f, l.frames[0][0], 0.011f);
            assertEquals(-55.5f, l.frames[0][1], 0.011f);
            assertEquals(-81.25f, l.frames[1][0], 0.011f);
            assertEquals(-99.0f, l.frames[1][2], 0.011f);
        } finally {
            java.io.File[] files = dir.listFiles();
            if (files != null) for (java.io.File f : files) f.delete();
            dir.delete();
        }
    }
}
