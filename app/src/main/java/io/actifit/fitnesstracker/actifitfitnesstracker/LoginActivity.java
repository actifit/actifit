package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.LinkMovementMethod;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.AnticipateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.core.splashscreen.SplashScreen;
import androidx.multidex.BuildConfig;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonObjectRequest;
import com.google.android.ump.ConsentDebugSettings;
import com.google.android.ump.ConsentForm;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.FormError;
import com.google.android.ump.UserMessagingPlatform;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;

public class LoginActivity extends BaseActivity {

    /** Set by dashboard and sign-out callers: after login, start the dashboard in a fresh task. */
    public static final String EXTRA_FRESH_TASK = "fresh_task";
    /** Set by screens that want the user back after login or Skip (Arena): Skip goes back to them, a new login opens the dashboard. */
    public static final String EXTRA_RETURN = "return_to_caller";

    /**
     * Copies the route extras of the intent that opened login/signup onto the next step (#219),
     * and a notification's "url", so a signup round trip still opens its link.
     */
    static Intent withRoute(Intent next, Intent from) {
        next.putExtra(EXTRA_FRESH_TASK, from.getBooleanExtra(EXTRA_FRESH_TASK, false))
                .putExtra(EXTRA_RETURN, from.getBooleanExtra(EXTRA_RETURN, false));
        String url = from.getStringExtra("url");
        if (url != null) next.putExtra("url", url);
        return next;
    }

    public String username = "";
    private String pkey = "";
    // volatile: also read off the main thread (AI, gadgets, video). Renewed by SessionToken.
    public static volatile String accessToken = "";
    private RequestQueue queue;
    boolean directionDecided = false;
    /** The user stored when login opened ("" if none): LoginRoute tells auto-login from a new login. */
    private String userAtOpen = "";
    /**
     * The login screen now open. Rotating it recreates the activity while a sign-in is still on
     * its way; the reply then belongs to the new one, or that stays open below the dashboard (#233).
     */
    private static WeakReference<LoginActivity> open = new WeakReference<>(null);
    private static int typedLogins = 0;
    /** The typed sign-in whose answer is awaited, 0 if none. Closing login (Skip, Back) gives it up. */
    private static int awaited = 0;
    /** Kept: a destroyed activity can't be asked for it any more. */
    private int taskId;

    EditText userEntry;
    EditText keyEntry;
    Button loginBtn;
    Button skipBtn;
    ActifitProgressDialog progress;
    private ActivityResultLauncher<ScanOptions> qrLauncher;
    private boolean recoveryDialogShown = false;

    Context ctx;

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        // launch splashscreen and append custom exit animation
        SplashScreen.installSplashScreen(this);



        super.onCreate(savedInstanceState);

        setContentView(R.layout.login_page);

        // installSplashScreen(this);
        // androidx.core.splashscreen.R.

        ctx = this;
        open = new WeakReference<>(this);
        taskId = getTaskId();

        qrLauncher = registerForActivityResult(new ScanContract(), result -> {
            if (result.getContents() != null && keyEntry != null) {
                keyEntry.setText(result.getContents());
            }
        });

        // load login hero image as background
        final ImageView heroImage = findViewById(R.id.login_hero);
        Handler uiAltHandler = new Handler(Looper.getMainLooper());
        String loginImgUrl = Utils.apiUrl(this) + getString(R.string.login_img_url);

        // Request the rank of the user while expecting a JSON response
        JsonObjectRequest imgRequest = new JsonObjectRequest(Request.Method.GET, loginImgUrl, null,
                new Response.Listener<JSONObject>() {
                    @Override
                    public void onResponse(JSONObject response) {
                        uiAltHandler.post(new Runnable() {
                            @Override
                            public void run() {

                                // fallback image
                                String url = getString(R.string.default_login_img);
                                if (response.has("imgUrl")) {
                                    try {
                                        url = response.getString("imgUrl");
                                    } catch (JSONException e) {
                                        e.printStackTrace();
                                    }
                                }

                                if (isFinishing() || isDestroyed()) {
                                    return;
                                }
                                Glide.with(ctx)
                                        .load(url)
                                        .into(new CustomTarget<Drawable>() {
                                            @Override
                                            public void onResourceReady(@NonNull Drawable resource,
                                                    @Nullable Transition<? super Drawable> transition) {
                                                heroImage.setImageDrawable(resource);
                                            }

                                            @Override
                                            public void onLoadCleared(@Nullable Drawable placeholder) {
                                            }
                                        });


                            }
                        });
                    }
                },
                error -> {
                    // error
                    Log.e(MainActivity.TAG, "Load image error");
                });

        queue = ActifitQueue.scoped(this);

        queue.add(imgRequest);

        // delay rendering to keep splashscreen showing while we check course of action
        // Set up an OnPreDrawListener to the root view.
        final View content = findViewById(android.R.id.content);
        content.getViewTreeObserver().addOnPreDrawListener(
                new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        // Check if the initial data is ready.
                        if (directionDecided) {
                            // The content is ready; start drawing.
                            content.getViewTreeObserver().removeOnPreDrawListener(this);
                            return true;
                        } else {
                            // The content is not ready; suspend.
                            return false;
                        }
                    }
                });

        final SharedPreferences sharedPreferences = getSharedPreferences("actifitSets", MODE_PRIVATE);

        username = sharedPreferences.getString("actifitUser", "");
        pkey = sharedPreferences.getString("actifitPst", "");
        userAtOpen = username;
        // signed out: a late token refresh from another screen must not count as a login
        if (username.isEmpty()) accessToken = "";

        if (userEntry != null) {
            userEntry.requestFocus();
        }

        // Actifit is for users 18 and over: ask Play for the age bracket before logging in
        AgeGate.check(this, bracket -> {
            if (isFinishing() || isDestroyed()) {
                // left the splash meanwhile: still sign out and tell the bot
                if (AgeBracket.isUnder18(bracket)) AgeGate.underAgeFound(getApplicationContext());
                return;
            }
            if (AgeBracket.isUnder18(bracket)) {
                AgeGate.underAgeFound(this);
                finish();
                return;
            }
            if (AgeGate.isBlocked(this)) {
                // flagged on an earlier launch and Play gave no 18+ since
                AgeGate.showBlocked(this);
                finish();
                return;
            }
            SignupStateStore signupStateStore = new SignupStateStore(this);
            queryAPI(username, pkey, true);
            if (SignupActivity.ENABLED && signupStateStore.exists()) {
                showSignupRecoveryDialog();
            }
        });
    }
    private void showSignupRecoveryDialog() {
        if (recoveryDialogShown || isFinishing() || isDestroyed()) {
            return;
        }
        recoveryDialogShown = true;
        ActifitDialog.builder(this)
                .setTitle(R.string.signup_resume_title)
                .setMessage(R.string.signup_resume_message)
                .setPositiveButton(R.string.signup_resume_action, (dialog, which) -> {
                    Intent intent = withRoute(new Intent(LoginActivity.this, SignupActivity.class), getIntent());
                    startActivity(intent);
                })
                .setNegativeButton(R.string.signup_not_now, null)
                .setNeutralButton(R.string.signup_discard_action,
                        (dialog, which) -> discardSignupRecoveryIfSafe())
                .show();
    }

    private void discardSignupRecoveryIfSafe() {
        SignupStateStore signupStateStore = new SignupStateStore(this);
        try {
            SignupState state = signupStateStore.load();
            if (state == null) {
                return;
            }
            if (state.canSafelyDiscard()) {
                signupStateStore.clear();
                Toast.makeText(this, R.string.signup_discarded, Toast.LENGTH_SHORT).show();
                return;
            }
            // Not "safe" to discard (a payment or account creation may be in progress). Warn
            // strongly about the consequences, but still let the user discard if they insist —
            // never trap them in an unwanted signup.
            ActifitDialog.builder(this)
                    .setTitle(R.string.signup_discard_warn_title)
                    .setMessage(R.string.signup_discard_warn_message)
                    .setNegativeButton(R.string.signup_not_now, null)
                    .setPositiveButton(R.string.signup_discard_action, (d, w) -> {
                        try {
                            signupStateStore.clear();
                            Toast.makeText(this, R.string.signup_discarded, Toast.LENGTH_SHORT).show();
                        } catch (SignupStateStore.SignupStateStoreException ex) {
                            ActifitDialog.builder(this)
                                    .setTitle(R.string.signup_recovery_error_title)
                                    .setMessage(R.string.signup_recovery_cleanup_error)
                                    .setCloseButton(null)
                                    .show();
                        }
                    })
                    .show();
        } catch (SignupStateStore.SignupStateStoreException e) {
            SignupActivity.showUnreadableSignupDialog(this, null);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        open = new WeakReference<>(this); // also when the user comes back to this one
        if (userEntry != null) {
            userEntry.requestFocus();
        }

    }

    private void queryAPI(final String userParam, final String pstKeyParam, boolean firstLoad) {
        if (userParam.equals("") || pstKeyParam.equals("")) {
            // if none has been set, show normal login screen
            assessLogin(false, firstLoad);
        } else {
            // otherwise check if user can skip login
            String loginAuthUrl = Utils.apiUrl(this) + getString(R.string.login_auth);

            JSONObject loginSettings = new JSONObject();
            try {
                loginSettings.put(getString(R.string.username_param), userParam);
                loginSettings.put(getString(R.string.pkey_param), pstKeyParam);
                loginSettings.put(getString(R.string.bchain_param), "HIVE");// default always HIVE
                loginSettings.put(getString(R.string.keeploggedin_param), true);// TODO make dynamic
                loginSettings.put(getString(R.string.login_source),
                        getString(R.string.android) + BuildConfig.VERSION_NAME);
            } catch (JSONException e) {
                // Log.e(MainActivity.TAG, e.getMessage());
            }
            AgeGate.putBracket(loginSettings);
            final int typed = firstLoad ? 0 : ++typedLogins;
            if (!firstLoad) awaited = typed;

            // grab auth token for logged in user
            JsonObjectRequest loginRequest = new JsonObjectRequest(Request.Method.POST,
                    loginAuthUrl, loginSettings,
                    response -> {
                        // an under-18 found while this login was in flight: keep it signed out
                        if (AgeGate.isBlocked(this)) {
                            AgeGate.showBlocked(this);
                            finish();
                            return;
                        }
                        if (!firstLoad && !isAwaited(typed)) return;
                        // store token for reuse when saving settings
                        try {
                            // an automatic login must not bring its account back after another one
                            // signed in or a sign-out, nor get ahead of the account just typed
                            if (response.has("success")
                                    && (!firstLoad || (awaited == 0 && isStored(userParam, pstKeyParam)))) {
                                accessToken = response.getString(getString(R.string.login_token));

                                // also store username and posting key
                                final SharedPreferences sharedPreferences = getSharedPreferences("actifitSets",
                                        MODE_PRIVATE);
                                // another account can still be stored here (its automatic login failed)
                                LastPostDate.adoptLegacy(sharedPreferences,
                                        sharedPreferences.getString("actifitUser", ""));
                                SharedPreferences.Editor editor = sharedPreferences.edit();
                                editor.putString("actifitUser", userParam
                                        .trim().toLowerCase().replace("@", ""));
                                editor.putString("actifitPst", pstKeyParam);
                                editor.apply();
                                AgeGate.reportIfNeeded(this);
                            }
                        } catch (JSONException e) {
                            e.printStackTrace();
                        }
                        loginAnswered(firstLoad);
                    },
                    error -> {
                        if (AgeGate.isBlocked(this)) {
                            AgeGate.showBlocked(this);
                            finish();
                            return;
                        }
                        if (!firstLoad && !isAwaited(typed)) return;
                        // a late refusal must not sign out another account
                        if (firstLoad ? AgeGate.blockIfRestricted(this, userParam, error)
                                : AgeGate.blockIfRestricted(this, error)) {
                            finish();
                            return;
                        }
                        // error
                        Log.e(MainActivity.TAG, "Login error");
                        loginAnswered(firstLoad);
                    });

            // to enable waiting for longer time with extra retry
            loginRequest.setRetryPolicy(new DefaultRetryPolicy(
                    MainActivity.connectTimeout,
                    MainActivity.connectMaxRetries,
                    MainActivity.connectSubsequentRetryDelay));

            queue.add(loginRequest);

        }
    }

    /** The login screen that answers to this one's requests: itself, its recreated copy, or null if the user left. */
    private LoginActivity screenNow() {
        if (!isFinishing() && !isDestroyed()) return this;
        LoginActivity now = open.get();
        return now == null || now.isFinishing() || now.isDestroyed() || now.taskId != taskId ? null : now;
    }

    /** False for a typed sign-in the user has replaced with a newer one or given up; true only once. */
    private static boolean isAwaited(int typed) {
        if (typed != awaited) return false;
        awaited = 0;
        return true;
    }

    /** Skip, Back or done. Not called when Android closes or recreates login itself (rotation, a notification tap). */
    @Override
    public void finish() {
        awaited = 0;
        super.finish();
    }

    private void loginAnswered(boolean firstLoad) {
        LoginActivity now = screenNow();
        if (now == this) {
            assessLogin(awaited == 0, firstLoad); // no "incorrect" message while the typed one is on its way
        } else if (now != null && (!firstLoad || !accessToken.isEmpty())) {
            // a failed automatic login says nothing here: the new screen sends its own
            now.assessLogin(!firstLoad, false);
        }
    }

    private void proceedMain() {
        if (isFinishing()) return; // a second answer must not open a second dashboard
        // has login
        Intent mainIntent = new Intent(this, MainActivity.class);
        String url = getIntent().getStringExtra("url");
        if (url != null) mainIntent.putExtra("url", url);
        // EXTRA_FRESH_TASK (dashboard, sign-out) and EXTRA_RETURN (Arena) say who opened login;
        // LoginRoute decides where each case goes
        LoginRoute.Next next = LoginRoute.afterLogin(
                LoginRoute.caller(getIntent().getBooleanExtra(EXTRA_FRESH_TASK, false),
                        getIntent().getBooleanExtra(EXTRA_RETURN, false)),
                !isTaskRoot() && inOwnTask(), hasStoredUser(), storedUser().equals(userAtOpen));
        if (next == LoginRoute.Next.BACK) {
            directionDecided = true;
            finish();
            return;
        }
        if (next == LoginRoute.Next.FRESH_DASHBOARD) {
            mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        }
        startActivity(mainIntent);

        // let's close splashscreen
        directionDecided = true;

        // must finish this activity (the login activity will not be shown when click
        // back in main activity)
        finish();
    }

    private String storedUser() {
        return getSharedPreferences("actifitSets", MODE_PRIVATE).getString("actifitUser", "");
    }

    private boolean isStored(String user, String key) {
        return storedUser().equals(user)
                && getSharedPreferences("actifitSets", MODE_PRIVATE).getString("actifitPst", "").equals(key);
    }

    private boolean hasStoredUser() {
        return !storedUser().isEmpty();
    }

    /**
     * This task is one of ours (its root is our activity). False when another app started the
     * exported login into its own task: the route extras are then ignored (#222).
     */
    private boolean inOwnTask() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am == null) return false;
        for (ActivityManager.AppTask task : am.getAppTasks()) {
            ActivityManager.RecentTaskInfo info;
            try {
                info = task.getTaskInfo();
            } catch (IllegalArgumentException gone) {
                continue; // that task was removed after getAppTasks()
            }
            // TaskInfo.taskId is API 29+; on Android 9 (our minSdk) persistentId is the same id
            int id = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? info.taskId : info.persistentId;
            if (id == getTaskId()) {
                return info.baseActivity != null && getPackageName().equals(info.baseActivity.getPackageName());
            }
        }
        return false;
    }

    private void assessLogin(boolean notify, boolean firstLoad) {

        // access token works and a user is stored, let's proceed. A token with no stored user is
        // a refresh from before sign-out that landed late: still signed out (#222)
        if (!accessToken.equals("") && !hasStoredUser()) accessToken = "";
        if (!accessToken.equals("")) {
            proceedMain();
        } else {
            if (firstLoad) {
                initializeItems();
            }
            // problem logging in
            if (progress != null && progress.isShowing()) {
                progress.dismiss();
            }
            if (notify) {
                Toast.makeText(ctx, getString(R.string.incorrect_credentials), Toast.LENGTH_LONG).show();
            }

        }
    }

    private void initializeItems() {

        // let's close splashscreen
        directionDecided = true;

        userEntry = findViewById(R.id.username_login);
        keyEntry = findViewById(R.id.posting_key_login);
        loginBtn = findViewById(R.id.loginButton);
        skipBtn = findViewById(R.id.skipButton);

        // handle enter keys in username/key fields
        userEntry.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_NULL) {
                // event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() ==
                // KeyEvent.KEYCODE_ENTER) {
                handleLoginCase();
                // Return true to indicate that the event has been handled
                return true;
            }
            // Return false if the event should propagate to other listeners
            return false;
        });

        keyEntry.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_NULL) {
                // event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() ==
                // KeyEvent.KEYCODE_ENTER) {
                handleLoginCase();
                // Return true to indicate that the event has been handled
                return true;
            }
            // Return false if the event should propagate to other listeners
            return false;
        });

        // handle login button click
        loginBtn.setOnClickListener(view -> {
            handleLoginCase();
        });

        skipBtn.setOnClickListener(view -> proceedMain());

        Button qrCodeButton = findViewById(R.id.qrCodeButton);
        qrCodeButton.setOnClickListener(v -> qrLauncher.launch(
            new ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("Scan your Private Posting Key QR code")
                .setBeepEnabled(false)
                .setOrientationLocked(false)
        ));

        // make sure PPKey link click works
        TextView ppHelpLink = findViewById(R.id.posting_key_link);
        ppHelpLink.setMovementMethod(LinkMovementMethod.getInstance());

        TextView createAccountLink = findViewById(R.id.username_create_account_link);
        if (SignupActivity.ENABLED) {
            createAccountLink.setOnClickListener(v -> {
                Intent intent = withRoute(new Intent(LoginActivity.this, SignupActivity.class), getIntent());
                startActivity(intent);
            });
        } else {
            createAccountLink.setMovementMethod(LinkMovementMethod.getInstance());
        }

        // display content
        View loginContainer = findViewById(R.id.loginContainer);
        loginContainer.setVisibility(View.VISIBLE);

    }

    private void handleLoginCase() {
        // validate input values
        if (userEntry.length() == 0) {
            userEntry.setError(getString(R.string.field_required));
            return;
        }
        if (keyEntry.length() == 0) {
            keyEntry.setError(getString(R.string.field_required));
            return;
        }
        try {
            // show progress
            progress = new ActifitProgressDialog(ctx);
            progress.setMessage(getString(R.string.validating_credentials));
            // if (progress.getWindow().isActive()) {
            progress.show();
            // }
        } catch (Exception excp) {
            Log.e(MainActivity.TAG, "Dialog error login");
            return;
        }

        // reset access token
        accessToken = "";
        queryAPI(userEntry.getText().toString().toLowerCase().trim(), keyEntry.getText().toString(), false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (progress != null && progress.isShowing()) {
            progress.dismiss();
        }
    }
}