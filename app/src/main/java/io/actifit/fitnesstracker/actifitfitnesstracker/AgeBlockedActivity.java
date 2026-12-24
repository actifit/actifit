package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

/**
 * The one screen an under-18 user sees: a neutral line, no age field, no retry, no appeal.
 * Back closes the app. Not a BaseActivity, whose age check would open this screen again.
 */
public class AgeBlockedActivity extends AppCompatActivity {
    /** Several refusals can arrive at once (login, token refresh, age report): show it once. */
    static volatile boolean showing;

    @Override
    protected void attachBaseContext(Context newBase) {
        // the language chosen in the app, as BaseActivity does
        super.attachBaseContext(LocaleManager.setLocale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showing = true;
        setContentView(R.layout.activity_age_blocked);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishAffinity();
            }
        });
    }

    @Override
    protected void onDestroy() {
        showing = false;
        super.onDestroy();
    }
}
