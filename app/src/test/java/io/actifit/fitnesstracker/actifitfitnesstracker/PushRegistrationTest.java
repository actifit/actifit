package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Push registration sends the session token, like the other signed-in calls. */
public class PushRegistrationTest {

    @Test
    public void theOnlyRegistrationCallSendsTheSessionToken() throws Exception {
        File dir = new File("src/main");
        if (!dir.isDirectory()) dir = new File("app/src/main");
        dir = new File(dir, "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java"));
        assertTrue(files != null && files.length > 50);
        StringBuilder callers = new StringBuilder();
        for (File f : files) {
            if (code(f).contains("R.string.register_user_token_notifications")) callers.append(f.getName());
        }
        assertEquals("MainActivity.java", callers.toString());

        String main = code(new File(dir, "MainActivity.java")).replaceAll("\\s+", "");
        int start = main.indexOf("privatevoidsendRegistrationToServer(){");
        int post = main.indexOf(".httpPost(", start);
        assertTrue(start >= 0 && post > start);
        String call = main.substring(start, post);
        assertTrue("only when there is a session", call.contains(
                "Stringsession=LoginActivity.accessToken;if(session!=null&&!session.isEmpty()){headers.add("));
        assertTrue(call.contains("newString[]{getString(R.string.validation_header),"
                + "getString(R.string.validation_pre_data)+\"\"+session}"));
    }

    private static String code(File f) throws Exception {
        return DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }
}
