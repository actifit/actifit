package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;

/** Signs the account out on this device: what Settings' log out link has always removed. */
final class SessionReset {
    private SessionReset() {}

    static void signOut(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences("actifitSets", Context.MODE_PRIVATE);
        // while we still know whose it is, so the next account doesn't inherit it
        LastPostDate.adoptLegacy(prefs, prefs.getString("actifitUser", ""));
        SharedPreferences.Editor editor = prefs.edit();
        editor.remove("actifitUser");
        editor.remove("actifitPst");

        editor.remove("userRank");
        editor.remove("userRankUpdateDate");
        editor.remove("actvKey");
        editor.remove("fundsPass");
        // the caller's context, as before: some of these keys are translated strings
        editor.remove(ctx.getString(R.string.three_speak_saved_token));
        editor.remove(ctx.getString(R.string.sting_chat_comm_count));

        editor.remove(ctx.getString(R.string.daily_free_reward));
        editor.remove(ctx.getString(R.string.daily_5k_reward));
        editor.remove(ctx.getString(R.string.daily_7k_reward));
        editor.remove(ctx.getString(R.string.daily_10k_reward));
        // the spirit animal belongs to the account (kept on the bot): the
        // widget and the next account on this phone must not show it
        editor.remove(CompanionUtil.PREF_COMPANION);
        editor.remove(CompanionUtil.PREF_COMPANION_AUTO);
        editor.remove(CompanionApi.PREF_OWNER);
        editor.remove(CompanionApi.PREF_DIRTY);

        editor.apply();
        CompanionApi.onLogout();
        LoginActivity.accessToken = "";
        MainActivity.username = "";
        MainActivity.userRank = "";
        MainActivity.userFullBalance = 0.0;
    }
}
