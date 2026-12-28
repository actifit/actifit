package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Asset amounts must serialize without BigInteger.longValueExact(), which Android only has from
 * API 31: below that (our minSdk is 28) it threw NoSuchMethodError while signing (#225).
 */
public class AssetAmountTest {

    private static byte[] asset(String a) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        HiveTx.writeAsset(out, a);
        return out.toByteArray();
    }

    /** int64 little-endian amount, precision byte, 7-byte symbol. */
    private static byte[] expected(long satoshis, int precision, String symbol) {
        byte[] b = new byte[16];
        for (int i = 0; i < 8; i++) b[i] = (byte) (satoshis >>> (8 * i));
        b[8] = (byte) precision;
        byte[] sym = symbol.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(sym, 0, b, 9, sym.length);
        return b;
    }

    @Test
    public void everydayAmountsSerializeAsBefore() {
        assertArrayEquals(expected(1000, 3, "STEEM"), asset("1.000 HIVE"));
        assertArrayEquals(expected(12345, 3, "SBD"), asset("12.345 HBD"));
        assertArrayEquals(expected(1, 6, "VESTS"), asset("0.000001 VESTS"));
        assertArrayEquals(expected(0, 3, "STEEM"), asset("0.000 HIVE"));
    }

    @Test
    public void theLargestInt64AmountStillFits() {
        assertArrayEquals(expected(Long.MAX_VALUE, 3, "STEEM"), asset("9223372036854775.807 HIVE"));
    }

    @Test
    public void anAmountPastInt64IsRefusedNotWrapped() {
        // longValue() alone would wrap to a negative amount: the range check must refuse it
        for (String a : new String[]{"9223372036854775.808 HIVE", "99999999999999999999.000 HBD"}) {
            try {
                asset(a);
                fail("accepted " + a);
            } catch (ArithmeticException expected) {
                // ok
            }
        }
    }

    @Test
    public void noApi31ExactConversionsInTheApp() throws Exception {
        // BigInteger/BigDecimal *ValueExact() are API 31 on Android; minSdk is 28
        File main = new File("src/main");
        if (!main.isDirectory()) main = new File("app/src/main");
        File dir = new File(main, "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java"));
        assertTrue("no sources in " + dir, files != null && files.length > 0);
        List<String> bad = new ArrayList<>();
        for (File f : files) {
            String code = DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            if (code.matches("(?s).*\\b(?:long|int|short|byte)ValueExact\\s*\\(.*")) bad.add(f.getName());
        }
        assertTrue("API 31 *ValueExact() in: " + bad, bad.isEmpty());
    }

    /** lint skips whatever the baseline lists: a NewApi entry there would switch the release gate off for it. */
    @Test
    public void lintBaselineHidesNoNewApi() throws Exception {
        File baseline = new File("lint-baseline.xml");
        if (!new File("src/main").isDirectory()) baseline = new File("app/lint-baseline.xml");
        String s = new String(Files.readAllBytes(baseline.toPath()), StandardCharsets.UTF_8);
        assertTrue("lint-baseline.xml lists a NewApi issue - fix it instead of baselining it",
                !s.contains("id=\"NewApi\"") && !s.contains("id=\"InlinedApi\""));
    }
}
