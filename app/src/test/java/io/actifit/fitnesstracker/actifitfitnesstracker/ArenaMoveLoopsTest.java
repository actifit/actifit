package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

/**
 * The routine move loops must really animate: a re-encode once wrote 6.7 s per frame
 * (a slideshow). Parses each animated WebP's ANMF frame durations.
 */
public class ArenaMoveLoopsTest {
    private static final String[] KEYS = {"couch_knee_drop", "figure4_hip_thrust",
            "seated_windshield_wipers", "couch_hip_lift", "tabletop_kicks"};

    private static int[] frameDurationsMs(File f) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        java.util.List<Integer> out = new java.util.ArrayList<>();
        int i = 12;
        while (i + 8 <= b.limit()) {
            String id = new String(new byte[] {b.get(i), b.get(i + 1), b.get(i + 2), b.get(i + 3)}, "US-ASCII");
            int size = b.getInt(i + 4);
            if (id.equals("ANMF")) {
                int p = i + 8 + 12;
                out.add((b.get(p) & 0xff) | (b.get(p + 1) & 0xff) << 8 | (b.get(p + 2) & 0xff) << 16);
            }
            i += 8 + size + (size & 1);
        }
        int[] r = new int[out.size()];
        for (int k = 0; k < r.length; k++) r[k] = out.get(k);
        return r;
    }

    @Test
    public void everyMoveLoopIsARealAnimation() throws Exception {
        for (String key : KEYS) {
            File f = new File("src/main/res/raw/arena_loop_" + key + ".webp");
            if (!f.exists()) f = new File("app/src/main/res/raw/arena_loop_" + key + ".webp");
            assertTrue(key + " missing", f.exists());
            int[] d = frameDurationsMs(f);
            assertTrue(key + " frames", d.length > 20);
            int total = 0;
            for (int ms : d) {
                assertTrue(key + " frame too long: " + ms, ms <= 500);   // identical frames merge, summing time
                total += ms;
            }
            assertTrue(key + " cycle " + total, total > 2000 && total < 9000);
        }
    }
}
