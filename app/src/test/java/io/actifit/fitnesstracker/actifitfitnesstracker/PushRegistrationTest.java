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
        assertEquals("headers: created, two added, nothing taken out", 3, call.split("headers", -1).length - 1);
        assertTrue("and they are sent", main.startsWith(
                ".httpPost(urlStr,null,null,data.toString(),headers,20000);", post));
        assertTrue("for the stored account", call.startsWith("privatevoidsendRegistrationToServer(){"
                + "Stringuser=getSharedPreferences(\"actifitSets\",MODE_PRIVATE).getString(\"actifitUser\",\"\");"
                + "if(!user.isEmpty()){"));
        assertTrue(call.contains("data.put(\"user\",user);"));
        assertTrue("each new push token is registered", main.contains("commToken=task.getResult().getToken();"
                + "Threadthread=newThread(()->{try{sendRegistrationToServer();}"));
        assertTrue(main.contains("});thread.start();"));
    }

    private static String code(File f) throws Exception {
        return DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }
}
