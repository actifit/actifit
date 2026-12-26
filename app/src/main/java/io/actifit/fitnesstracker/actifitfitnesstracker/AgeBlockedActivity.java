package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

/**
 * The one screen an under-18 user sees: a neutral line and the support address for anyone
 * blocked by mistake. No age field, no retry. Back closes the app. Not a BaseActivity, whose
 * age check would open this screen again.
 */
public class AgeBlockedActivity extends AppCompatActivity {
    // The same contacts as the iOS block screen, kept out of the translations so no language
    // can get them wrong.
    private static final String SUPPORT_CONTACTS = "info@actifit.io"
            + "\nDiscord: https://links.actifit.io/discord"
            + "\nTelegram: https://t.me/actifit";

    @Override
    protected void attachBaseContext(Context newBase) {
        // the language chosen in the app, as BaseActivity does
        super.attachBaseContext(LocaleManager.setLocale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_age_blocked);
        ((TextView) findViewById(R.id.age_blocked_contact))
                .setText(getString(R.string.age_blocked_contact) + "\n" + SUPPORT_CONTACTS);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishAndRemoveTask();
            }
        });
    }
}
