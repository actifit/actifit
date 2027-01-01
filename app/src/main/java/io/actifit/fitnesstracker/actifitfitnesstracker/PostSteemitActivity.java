package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.bitcoinj.core.TransactionBroadcast.random;
import static java.lang.Integer.parseInt;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.Instrumentation;
import java.util.List;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.Html;
import android.text.TextWatcher;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.animation.ObjectAnimator;
import android.content.res.ColorStateList;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.widget.NestedScrollView;
import androidx.health.connect.client.HealthConnectClient;
import androidx.health.connect.client.PermissionController;
import androidx.lifecycle.LifecycleCoroutineScope;
import androidx.lifecycle.LifecycleOwnerKt;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.NetworkError;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonObjectRequest;
import com.google.gson.Gson;
import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.Markwon;
import io.noties.markwon.MarkwonConfiguration;
import io.noties.markwon.html.HtmlPlugin;
import io.noties.markwon.image.AsyncDrawable;
import io.noties.markwon.image.glide.GlideImagesPlugin;
import kotlin.Unit;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineStart;
import kotlinx.coroutines.Dispatchers;
import android.widget.ProgressBar;
import android.widget.ImageButton;
import com.google.android.material.snackbar.Snackbar;
import android.widget.Spinner;
import android.widget.ArrayAdapter;

public class PostSteemitActivity extends BaseActivity implements View.OnClickListener {

    private StepsDBHelper mStepsDBHelper;
    private String notification = "";
    private int min_step_limit = 1;
    private static final int min_reward_limit = 5000;
    private int min_char_count = 100;
    private Context steemit_post_context;

    // track Choosing Image Intent
    private static final int CHOOSING_IMAGE_REQUEST = 1234;

    // track choosing video intent
    private static final int CHOOSING_VID_REQUEST = 1235;

    private EditText steemitPostContent;
    private NestedScrollView nestedScrollView;

    private UploadedVideoModel selVidEntry;

    private Uri fileUri;
    private Bitmap bitmap;
    private ImageView image_preview;

    private EditText stepCountContainer;
    private Activity currentActivity;

    private boolean isEditorExpanded = false;

    // tracks whether user synched his HealthConnect data
    private static int healthConnectSyncDone = 0;

    // Health Connect workouts for the report date, read after a Health Connect sync when
    // "Show my workouts" is on. Shown in the post and its metadata; never part of rewards.
    private volatile List<WorkoutMapper.Workout> hcWorkouts = null;
    // bumped on every workouts read and every report-date switch; a read that finishes for an
    // older generation (e.g. the previous day) is ignored
    private final java.util.concurrent.atomic.AtomicInteger hcWorkoutsGeneration =
            new java.util.concurrent.atomic.AtomicInteger();
    // activity chips checked automatically from workouts (UI thread only); the user's own picks
    // are never in here, so they are never unchecked by us
    private final Set<String> workoutAutoCheckedChips = new java.util.HashSet<>();
    // chips the user unchecked after we auto-checked them; not re-checked on a later sync
    private final Set<String> workoutUserUncheckedChips = new java.util.HashSet<>();
    private boolean applyingWorkoutChips = false;

    // tracks whether user wants to post yesterday's data instead
    private static boolean yesterdayReport = false;


    EditText steemitPostTitle;

    TextView measureSectionLabel;

    TextView charCount, minCharCount, charInfo;

    TextView heightSizeUnit;
    TextView weightSizeUnit;
    TextView waistSizeUnit;
    TextView chestSizeUnit;
    TextView thighsSizeUnit;

    EditText steemitPostTags;

    ChipGroup activityChipGroup;
    ChipGroup activityChipGroupMore;
    ChipGroup tagsChipGroup;
    LinearProgressIndicator contentProgressBar;
    LinearLayout measurementsContent;

    Slider heightSize;
    Slider weightSize;
    Slider bodyFat;
    Slider chestSize;
    Slider thighsSize;
    Slider waistSize;

    TextView heightSizeValue;
    TextView weightSizeValue;
    TextView bodyFatValue;
    TextView waistSizeValue;
    TextView thighsSizeValue;
    TextView chestSizeValue;

    // MarkedView mdView;
    TextView mdView;
    private Markwon markwon;

    private static final String STATE_ACCOUNT = "composerAccount";

    String accountUsername, accountPostingKey, accountActivityCount, finalPostTitle, finalPostTags,
            finalPostContent;
    int selectedActivityCount;
    String heightVal, weightVal, waistVal, chestVal, thighsVal, bodyFatVal,
            heightUnit, weightUnit, waistUnit, chestUnit, thighsUnit;

    String selectedActivitiesVal;

    // Boolean fullAFITPayVal;

    /* CHANGES FOR FIXING IMAGE UPLOAD */
    private ActivityResultLauncher<Intent> imagePickerLauncher;
    private ActivityResultLauncher<Intent> videoPickerLauncher; // Added launcher for video
    // Use an ExecutorService for background tasks
    private ExecutorService executorService;
    final String TAG = "PostSteemitActivity";
    /* CHANGES FOR FIXING IMAGE UPLOAD */

    // required function to ask for proper read/write permissions on later Android
    // versions
    protected boolean shouldAskPermissions() {
        return true;
    }

    protected void askPermissions() {
        String[] permissions = {
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE"
        };
        int requestCode = 200;
        requestPermissions(permissions, requestCode);
    }

    @Override
    public void onClick(View view) {
        int i = view.getId();

        if (i == R.id.btn_choose_file) {
            showChoosingFile(0);
        } else if (i == R.id.btn_video_post) {
            openVideoSheet();
        }
    }

    private void openVideoSheet() {
        VideoUploadFragment dialog = new VideoUploadFragment(getApplicationContext(), LoginActivity.accessToken,
                this, true);
        dialog.show(getSupportFragmentManager(), "video_upload_fragment");
    }

    /** The preview shows the report as it will be posted: the attached video on top. */
    private void refreshPreview() {
        if (markwon == null || mdView == null || steemitPostContent == null) return;
        String text = steemitPostContent.getText().toString();
        try {
            markwon.setMarkdown(mdView, selVidEntry == null ? text
                    : ThreeSpeakVideo.withVideoAtTop(text, accountUsername, selVidEntry.permlink,
                            selVidEntry.embed_url, selVidEntry.frame_url));
        } catch (Exception e) {
            Log.e(MainActivity.TAG, "preview: " + e.getMessage());
        }
    }

    /** The "Video attached" card above the text box: shown while a video is attached. */
    private void showAttachedVideo() {
        refreshPreview();
        View card = findViewById(R.id.attachedVideoCard);
        if (card == null) return;
        if (selVidEntry == null) {
            card.setVisibility(View.GONE);
            return;
        }
        card.setVisibility(View.VISIBLE);
        View thumbFrame = findViewById(R.id.attachedThumbFrame);
        thumbFrame.setClipToOutline(true);
        ImageView thumb = findViewById(R.id.attachedThumb);
        String image = selVidEntry.frame_url != null ? selVidEntry.frame_url : selVidEntry.thumbnail_url;
        if (image != null) Glide.with(this).load(image).into(thumb);
        else thumb.setImageDrawable(null);
        TextView duration = findViewById(R.id.attachedDuration);
        duration.setVisibility(selVidEntry.duration > 0 ? View.VISIBLE : View.GONE);
        duration.setText(ThreeSpeakVideo.durationLabel(selVidEntry.duration));
        ((TextView) findViewById(R.id.attachedBody)).setText(selVidEntry.frame_url != null
                ? R.string.vid_attached_body_frame : R.string.vid_attached_body);
        final String player = selVidEntry.embed_url;
        thumbFrame.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(player)));
            } catch (Exception ignored) { }
        });
    }

    /** The permlink of the attached video, or null. */
    public String attachedVideoPermlink() {
        return selVidEntry == null ? null : selVidEntry.permlink;
    }

    /** Detaches the video from the report. */
    private void clearMainVid() {
        selVidEntry = null;
        getSharedPreferences("actifitSets", MODE_PRIVATE).edit().remove(ComposerDraft.videoKey(accountUsername)).apply();
        showAttachedVideo();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Shut down the executor service when the activity is destroyed
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdownNow(); // Use shutdownNow to interrupt ongoing tasks
        }
        // No need to explicitly recycle the bitmap here anymore
        // if you are only creating it within the background task
    }

    // handles the display of image selection
    private void showChoosingFile(int type) {

        // ensure we have proper permissions for image upload
        if (shouldAskPermissions()) {
            askPermissions();
        }

        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);

        if (type == 0) {
            intent.setType("image/*");
            imagePickerLauncher.launch(Intent.createChooser(intent, getString(R.string.select_img_title)));
        } else {
            intent.setType("video/*");
            videoPickerLauncher.launch(Intent.createChooser(intent, getString(R.string.select_img_title)));
        }

    }

    /**
     * Processes the selected image URI by loading a scaled bitmap off the main
     * thread
     * and then initiating the upload.
     *
     * @param imageUri The content URI of the selected image.
     */
    private void processImageForUpload(Uri imageUri) {
        // Store the URI if needed elsewhere
        fileUri = imageUri;

        // Show a message or progress indicator on the UI thread
        runOnUiThread(() -> {
            // Example: Toast, update a TextView, show a progress bar
            Toast.makeText(PostSteemitActivity.this, "Processing image...", Toast.LENGTH_SHORT).show();
            // showProgressBar();
        });

        executorService.submit(() -> {
            Bitmap scaledBitmap = null;
            InputStream inputStream = null;
            try {
                // --- Step 1: Load scaled bitmap for preview/processing ---
                // Open input stream from the Uri using ContentResolver
                inputStream = getContentResolver().openInputStream(imageUri);
                if (inputStream == null) {
                    throw new FileNotFoundException("Could not open input stream for URI: " + imageUri);
                }

                // Decode bounds to get image dimensions without loading the full image
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeStream(inputStream, null, options);

                // Close the stream after decoding bounds and open a new one for full decode
                try {
                    inputStream.close();
                } catch (IOException e) {
                    Log.e(TAG, "Error closing stream after bounds decode", e);
                }
                inputStream = getContentResolver().openInputStream(imageUri);
                if (inputStream == null) {
                    throw new FileNotFoundException("Could not re-open input stream for URI: " + imageUri);
                }

                // Calculate inSampleSize to scale down the image
                // Example: Target max dimensions 1024x1024. Adjust as needed.
                final int MAX_DIMENSION = 1024;
                int photoW = options.outWidth;
                int photoH = options.outHeight;
                int scaleFactor = 1;
                if (photoW > MAX_DIMENSION || photoH > MAX_DIMENSION) {
                    scaleFactor = Math.min(photoW / MAX_DIMENSION, photoH / MAX_DIMENSION);
                }
                // Ensure scale factor is at least 1
                if (scaleFactor < 1) {
                    scaleFactor = 1;
                }
                options.inSampleSize = scaleFactor;

                // Decode the image with inSampleSize set
                options.inJustDecodeBounds = false; // Now load the actual bitmap
                scaledBitmap = BitmapFactory.decodeStream(inputStream, null, options);

                if (scaledBitmap == null) {
                    throw new IOException("Failed to decode bitmap from stream for URI: " + imageUri);
                }

                // --- Step 2: Initiate Upload ---
                // Pass the original Uri and potentially the scaled bitmap to your upload
                // utility
                // Make sure Utils.uploadFile is thread-safe or correctly uses background
                // threads itself.
                // Assuming Utils.uploadFile takes the original Uri for data streaming
                // and the scaled bitmap for related operations (like preview/thumbnail).
                Log.d(TAG, "Bitmap decoded (scaled). Dimensions: " + scaledBitmap.getWidth() + "x"
                        + scaledBitmap.getHeight());

                // This call *must not* block the current background thread excessively.
                // If Utils.uploadFile does heavy work (like actual network upload),
                // it should handle its own threading internally.
                Utils.uploadFile(scaledBitmap, imageUri, steemitPostContent, getApplicationContext(),
                        PostSteemitActivity.this);

                // --- Step 3: Update UI or indicate completion ---
                runOnUiThread(() -> {
                    // Example: Hide progress bar, show success message
                    Toast.makeText(PostSteemitActivity.this, "Image processed and upload initiated.",
                            Toast.LENGTH_SHORT).show();
                    // hideProgressBar();
                });

            } catch (FileNotFoundException e) {
                Log.e(TAG, "File not found processing URI: " + imageUri, e);
                handleProcessingError("Error: File not found.", e);
            } catch (IOException e) {
                Log.e(TAG, "IO Error processing URI: " + imageUri, e);
                handleProcessingError("Error reading image data.", e);
            } catch (OutOfMemoryError e) {
                // Catch OOM here specifically, although scaled loading significantly reduces
                // risk
                Log.e(TAG, "OutOfMemoryError processing URI: " + imageUri, e);
                handleProcessingError("Error: Image too large or memory issue.", e);
            } catch (Exception e) {
                // Catch any other unexpected errors during processing
                Log.e(TAG, "Unexpected error processing URI: " + imageUri, e);
                handleProcessingError("An unexpected error occurred.", e);
            } finally {
                // Close the input stream in finally block
                if (inputStream != null) {
                    try {
                        inputStream.close();
                    } catch (IOException e) {
                        Log.e(TAG, "Error closing input stream", e);
                    }
                }
                // The scaledBitmap might be recycled by the caller (Utils.uploadFile)
                // or if not needed afterwards. If you store it as a member,
                // manage its lifecycle (recycle when done or before loading new).
                // For this example, we pass it to Utils.uploadFile and assume
                // Utils or subsequent logic handles its lifecycle.
                // if (scaledBitmap != null && !scaledBitmap.isRecycled()) {
                // // If you don't need the scaledBitmap after passing it to Utils.uploadFile
                // // you might recycle it here, *but* ensure Utils.uploadFile is done with it.
                // // scaledBitmap.recycle();
                // }
            }
        });
    }

    /**
     * Helper to handle processing errors and update UI on the main thread.
     */
    private void handleProcessingError(final String userMessage, final Throwable error) {
        runOnUiThread(() -> {
            // Example: Show toast and hide progress bar
            Toast.makeText(PostSteemitActivity.this, userMessage, Toast.LENGTH_LONG).show();
            // hideProgressBar();
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (bitmap != null) {
            bitmap.recycle();
        }

        if (requestCode == CHOOSING_IMAGE_REQUEST && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            fileUri = data.getData();
            try {
                bitmap = MediaStore.Images.Media.getBitmap(getContentResolver(), fileUri);

                Utils.uploadFile(bitmap, fileUri, steemitPostContent, getApplicationContext(),
                        PostSteemitActivity.this);

            } catch (IOException e) {
                e.printStackTrace();
            }
        } else if (requestCode == CHOOSING_VID_REQUEST && resultCode == RESULT_OK && data != null
                && data.getData() != null) {
            // here capture video
            fileUri = data.getData();

            // uploadThumbnail(Utils.generateThumbnail(getApplicationContext(), fileUri));
            // uploadVideo();
        }
    }

    private HealthConnectManager healthConnectManager;

    private final AtomicBoolean healthConnectCheckRunning = new AtomicBoolean(false);
    private LifecycleCoroutineScope lifecycleCoroutineScope;
    private final ActivityResultLauncher<Set<String>> hcRequestPermissionsLauncher = registerForActivityResult(
            PermissionController.createRequestPermissionResultContract(),
            grantedPermissions -> {
                if (grantedPermissions.containsAll(healthConnectManager.permissions)) {
                    Log.d(TAG, "All required HC permissions granted.");
                    checkHealthConnectAndFetchSteps();
                } else {
                    Log.w(TAG, "Not all required HC permissions were granted.");
                    Toast.makeText(PostSteemitActivity.this, "Steps data can't be synced without permission.",
                            Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_ACCOUNT, accountUsername);
    }

    /**
     * Android puts the fields' text back here. If another account signed in since, that text
     * belongs to the previous one and would be saved as this one's draft (#239).
     */
    @Override
    protected void onRestoreInstanceState(Bundle state) {
        if (ComposerDraft.sameAccount(state.getString(STATE_ACCOUNT), accountUsername)) {
            super.onRestoreInstanceState(state);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {

        StrictMode.ThreadPolicy policy = new StrictMode.ThreadPolicy.Builder().permitAll().build();
        StrictMode.setThreadPolicy(policy);

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_post_steemit);

        Button expandBtn = findViewById(R.id.btn_expand_editor);
        expandBtn.setText("");
        expandBtn.setOnClickListener(v -> {
            isEditorExpanded = !isEditorExpanded;
            toggleEditorMode(isEditorExpanded);
        });
        Button aiButton = findViewById(R.id.btn_ai_suggest);
        aiButton.setOnClickListener(v -> showAiPopup());
        healthConnectManager = new HealthConnectManager(this);
        lifecycleCoroutineScope = LifecycleOwnerKt.getLifecycleScope(this);

        /*
         * Toolbar postToolbar = findViewById(R.id.post_toolbar);
         * setSupportActionBar(postToolbar);
         */

        // setting context
        this.steemit_post_context = this;

        // getting an instance of DB handler
        mStepsDBHelper = new StepsDBHelper(this);

        // grabbing instances of input data sources
        stepCountContainer = findViewById(R.id.steemit_step_count);

        // set initial steps display value
        int stepCount = mStepsDBHelper.fetchTodayStepCount();
        // display step count while ensuring we don't display negative value if no steps
        // tracked yet
        stepCountContainer.setText(String.valueOf((Math.max(stepCount, 0))), TextView.BufferType.EDITABLE);

        // retrieving account data for simple reuse. Data is not stored anywhere outside
        // actifit App.
        final SharedPreferences sharedPreferences = getSharedPreferences("actifitSets", MODE_PRIVATE);

        accountUsername = sharedPreferences.getString("actifitUser", "");
        // the draft and attached video are kept per account (#234); an older shared one goes to
        // this account unless it already has its own
        ComposerDraft.adoptLegacy(sharedPreferences, accountUsername);

        accountPostingKey = sharedPreferences.getString("actifitPst", "");

        steemitPostTitle = findViewById(R.id.steemit_post_title);

        steemitPostContent = findViewById(R.id.steemit_post_text);

        measureSectionLabel = findViewById(R.id.measurements_section_lbl);

        nestedScrollView = findViewById(R.id.nestedScrollView);

        heightSizeUnit = findViewById(R.id.measurements_height_unit);
        weightSizeUnit = findViewById(R.id.measurements_weight_unit);
        waistSizeUnit = findViewById(R.id.measurements_waistsize_unit);
        chestSizeUnit = findViewById(R.id.measurements_chest_unit);
        thighsSizeUnit = findViewById(R.id.measurements_thighs_unit);

        charCount = findViewById(R.id.charCount);
        minCharCount = findViewById(R.id.minCharCount);
        charInfo = findViewById(R.id.charInfo);

        // final EditText steemitPostContentInner =
        // findViewById(R.id.steemit_post_text);
        steemitPostTags = findViewById(R.id.steemit_post_tags);
        tagsChipGroup = findViewById(R.id.tags_chip_group);

        activityChipGroup = findViewById(R.id.activity_chip_group);
        activityChipGroupMore = findViewById(R.id.activity_chip_group_more);

        heightSize = findViewById(R.id.measurements_height);
        weightSize = findViewById(R.id.measurements_weight);
        bodyFat = findViewById(R.id.measurements_bodyfat);
        chestSize = findViewById(R.id.measurements_chest);
        thighsSize = findViewById(R.id.measurements_thighs);
        waistSize = findViewById(R.id.measurements_waistsize);

        heightSizeValue = findViewById(R.id.measurements_height_value);
        weightSizeValue = findViewById(R.id.measurements_weight_value);
        bodyFatValue = findViewById(R.id.measurements_bodyfat_value);
        waistSizeValue = findViewById(R.id.measurements_waistsize_value);
        thighsSizeValue = findViewById(R.id.measurements_thighs_value);
        chestSizeValue = findViewById(R.id.measurements_chest_value);

        heightSizeUnit = findViewById(R.id.measurements_height_unit);
        weightSizeUnit = findViewById(R.id.measurements_weight_unit);
        waistSizeUnit = findViewById(R.id.measurements_waistsize_unit);
        chestSizeUnit = findViewById(R.id.measurements_chest_unit);
        thighsSizeUnit = findViewById(R.id.measurements_thighs_unit);

        contentProgressBar = findViewById(R.id.content_progress_bar);
        measurementsContent = findViewById(R.id.measurements_content);

        mdView = findViewById(R.id.md_view);

        // call from code
        // MarkedView mdView = new MarkedView(this);


        markwon = Markwon.builder(steemit_post_context)
                // .usePlugin(ImagesPlugin.create())
                // support HTML
                // .usePlugin(HtmlPlugin.create())
                .usePlugin(HtmlPlugin.create())

                // for handling link clicks
                .usePlugin(new AbstractMarkwonPlugin() {
                    @Override
                    public void configureConfiguration(MarkwonConfiguration.Builder builder) {
                        builder.linkResolver((view, link) -> {
                            // react to link click here

                            // Create an Intent to open the URL in an external browser
                            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                            // Verify that there's an app available to handle this intent
                            if (intent.resolveActivity(view.getContext().getPackageManager()) != null) {
                                view.getContext().startActivity(intent);
                            }
                        });
                    }
                })

                // handle images via available picasso
                // .usePlugin(PicassoImagesPlugin.create(Picasso.get()))

                // handle images via picasso
                // handle images via available glide
                .usePlugin(GlideImagesPlugin.create(steemit_post_context))

                .build();

        // hook change event for report content preview and saving the text to prevent
        // data loss
        steemitPostContent.addTextChangedListener(new TextWatcher() {

            @Override
            public void afterTextChanged(Editable s) {
            }

            @Override
            public void beforeTextChanged(CharSequence s, int start,
                                          int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start,
                                      int before, int count) {
                // preview and saved draft follow every change, clearing the text included
                refreshPreview();
                SharedPreferences.Editor editor = sharedPreferences.edit();
                editor.putString(ComposerDraft.textKey(accountUsername), steemitPostContent.getText().toString());
                editor.apply();
                if (s.length() < min_char_count) {
                    charCount.setTextColor(getResources().getColor(R.color.actifitRed));
                } else {
                    charCount.setTextColor(getResources().getColor(R.color.actifitDarkGreen));
                }
                // set text count
                charCount.setText(s.length() + "");
                // update progress bar
                if (contentProgressBar != null) {
                    int prog = Math.min(s.length() * 100 / min_char_count, 100);
                    contentProgressBar.setProgress(prog);
                    contentProgressBar.setIndicatorColor(prog >= 100
                            ? getResources().getColor(R.color.actifitDarkGreen)
                            : getResources().getColor(R.color.actifitRed));
                }

            }
        });

        // try to load any previously selected vid

        // Retrieve the JSON string from SharedPreferences
        try {
            String json = sharedPreferences.getString(ComposerDraft.videoKey(accountUsername), "");
            // Convert back to UploadedVideoModel
            Gson gson = new Gson();
            selVidEntry = gson.fromJson(json, UploadedVideoModel.class);
        } catch (Exception ex1) {
            ex1.printStackTrace();
        }

        // try to load editor content if it was stored previously
        String priorContent = sharedPreferences.getString(ComposerDraft.textKey(accountUsername), "");
        if (!priorContent.trim().isEmpty()) {
            steemitPostContent.setText(priorContent);

        } else {
            // pick random hint
            // Generate a random integer between 1 and 6
            int minValue = 1;
            int maxValue = parseInt(getString(R.string.report_text_hint_count));
            int randomNumber = random.nextInt(maxValue - minValue + 1) + minValue;
            String resourceName = "report_text_hint_" + randomNumber;
            int resourceId = getResources().getIdentifier(resourceName, "string", getPackageName());

            steemitPostContent.setHint(getString(resourceId));

        }

        refreshPreview();
        // set markdown text pattern. ('contents' object is markdown text)
        // mdView.setMDText(steemitPostContent.getText().toString());

        // hooking to date change event for activity

        // need to check if user switched to fetch yesterday's data

        MaterialButtonToggleGroup reportDateOptionGroup = findViewById(R.id.report_date_option_group);

        // check if the user is allowed to post yesterday's report
        Calendar myCalendar = Calendar.getInstance();

        myCalendar.add(Calendar.DATE, -1);

        // get yesterday's date
        String currentDate = new SimpleDateFormat("yyyyMMdd").format(
                myCalendar.getTime());
        // check last recorded post date
        if (LastPostDate.hasPostedSince(sharedPreferences, accountUsername, currentDate)) {
            // need to disable yesterday's option
            findViewById(R.id.report_yesterday_option).setEnabled(false);
            yesterdayReport = false;
            // ensure today is selected
            reportDateOptionGroup.check(R.id.report_today_option);
        }

        // make sure to select proper button in case it was previously set
        if (yesterdayReport) {
            reportDateOptionGroup.check(R.id.report_yesterday_option);
        } else {
            reportDateOptionGroup.check(R.id.report_today_option);
        }

        final TextView syncAgainNotice = findViewById(R.id.sync_again_notice);

        // event listener for change in selection
        reportDateOptionGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;

            // if user had synced before, we need to notify that they need to sync again
            // after change of date
            if (healthConnectSyncDone > 0) {
                syncAgainNotice.setVisibility(View.VISIBLE);
                healthConnectSyncDone = 0;
            }
            resetHcWorkouts();

            if (checkedId == R.id.report_today_option) {// we have today's option
                // set initial steps display value
                int stepCount1 = mStepsDBHelper.fetchTodayStepCount();
                // display step count while ensuring we don't display negative value if no steps
                // tracked yet
                stepCountContainer.setText(String.valueOf((Math.max(stepCount1, 0))), TextView.BufferType.EDITABLE);

                yesterdayReport = false;
            } else if (checkedId == R.id.report_yesterday_option) {
                int stepCount1;// yesterday's option
                // set initial steps display value
                stepCount1 = mStepsDBHelper.fetchYesterdayStepCount();
                // display step count while ensuring we don't display negative value if no steps
                // tracked yet
                stepCountContainer.setText(String.valueOf((Math.max(stepCount1, 0))), TextView.BufferType.EDITABLE);

                yesterdayReport = true;
            }
        });

        // Initialize the ExecutorService
        executorService = Executors.newSingleThreadExecutor(); // Use a single thread for serial processing

        Button btnChooseFile = (Button) findViewById(R.id.btn_choose_file);
        btnChooseFile.setText("");
        btnChooseFile.setOnClickListener(this);

        Button btnVideoPost = (Button) findViewById(R.id.btn_video_post);
        btnVideoPost.setText("");
        btnVideoPost.setOnClickListener(this);
        findViewById(R.id.attachedChange).setOnClickListener(v -> openVideoSheet());
        findViewById(R.id.attachedRemove).setOnClickListener(v -> clearMainVid());
        // can't be posted: a video from before the 3Speak embed service (no player link), or one
        // another account left in the draft that older versions shared (#234)
        if (selVidEntry != null && !ThreeSpeakVideo.isOwnedBy(selVidEntry.embed_url, accountUsername)) {
            clearMainVid();
        }
        if (selVidEntry == null) {
            // the card is the one place a video lives: a video left in the text is attached
            UploadedVideoModel inText = ThreeSpeakVideo.videoInText(
                    steemitPostContent.getText().toString(), accountUsername);
            if (inText != null) {
                String frame = getSharedPreferences("threespeakThumbs", MODE_PRIVATE)
                        .getString(inText.permlink, null);
                inText.frame_url = frame;
                inText.thumbnail_url = frame;
                setMainVid(inText);
            }
        }
        if (selVidEntry != null) {
            // a draft from builds 82/83 has the video in its text: the card shows it now
            String text = steemitPostContent.getText().toString();
            if (ThreeSpeakVideo.isInContent(text, selVidEntry.embed_url)) {
                steemitPostContent.setText(ThreeSpeakVideo.stripVideoLinks(text, accountUsername,
                        selVidEntry.permlink, selVidEntry.embed_url));
            }
            // builds 82/83 kept a posted video saved: drop it if its report already exists
            final String user = accountUsername, permlink = selVidEntry.permlink;
            new Thread(() -> {
                if (VideoUploadFragment.alreadyPosted(user, permlink)) {
                    runOnUiThread(() -> {
                        if (selVidEntry != null && permlink.equals(selVidEntry.permlink)) clearMainVid();
                    });
                }
            }).start();
        }
        showAttachedVideo();

        // Launcher for picking images
        imagePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            // Process the selected image Uri off the main thread
                            processImageForUpload(uri);
                        } else {
                            Log.e(TAG, "Image picker returned null Uri");
                            // Optional: Show a message to the user
                            Toast.makeText(PostSteemitActivity.this, "Failed to get image URI", Toast.LENGTH_SHORT)
                                    .show();
                        }
                    } else if (result.getResultCode() == Activity.RESULT_CANCELED) {
                        // User cancelled the operation
                        Log.d(TAG, "Image selection cancelled");
                        // Optional: Show a message or perform other action
                    } else {
                        // Handle other result codes if necessary
                        Log.e(TAG, "Image picker returned result code: " + result.getResultCode());
                        // Optional: Show an error message
                        Toast.makeText(PostSteemitActivity.this, "Image selection failed", Toast.LENGTH_SHORT).show();
                    }
                });

        // Launcher for picking videos (assuming similar handling structure needed)
        videoPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            // Handle the video Uri - this is where your original video logic goes
                            fileUri = uri; // Store video Uri if needed
                            // Assuming your video handling is separate from image bitmap loading
                            // Call your video processing/upload logic here, potentially also off the main
                            // thread
                            // uploadThumbnail(Utils.generateThumbnail(getApplicationContext(), fileUri));
                            // // This might need background thread
                            // uploadVideo(); // This definitely needs background thread
                            Log.d(TAG, "Video selected: " + uri);
                            Toast.makeText(PostSteemitActivity.this, "Video Selected (Processing not implemented)",
                                    Toast.LENGTH_SHORT).show(); // Placeholder
                        } else {
                            Log.e(TAG, "Video picker returned null Uri");
                            Toast.makeText(PostSteemitActivity.this, "Failed to get video URI", Toast.LENGTH_SHORT)
                                    .show();
                        }
                    } else if (result.getResultCode() == Activity.RESULT_CANCELED) {
                        Log.d(TAG, "Video selection cancelled");
                    } else {
                        Log.e(TAG, "Video picker returned result code: " + result.getResultCode());
                        Toast.makeText(PostSteemitActivity.this, "Video selection failed", Toast.LENGTH_SHORT).show();
                    }
                });

        // Adding default title content for the daily post

        // generating today's date
        Calendar mCalendar = Calendar.getInstance();
        String postTitle = getString(R.string.default_post_title);
        // set date in title accordingly
        if (yesterdayReport) {
            mCalendar.add(Calendar.DATE, -1);
        }
        postTitle += " " + new SimpleDateFormat("MMMM d yyyy").format(mCalendar.getTime());

        // postTitle += String.valueOf(mCalendar.get(Calendar.MONTH)+1)+" " +
        // String.valueOf(mCalendar.get(Calendar.DAY_OF_MONTH))+"/"+String.valueOf(mCalendar.get(Calendar.YEAR));
        steemitPostTitle.setText(postTitle);

        // initializing activity options
        String[] activity_type = {
                getString(R.string.Walking), getString(R.string.Jogging), getString(R.string.Running),
                getString(R.string.Cycling),
                getString(R.string.RopeSkipping), getString(R.string.Dancing), getString(R.string.Basketball),
                getString(R.string.Football),
                getString(R.string.Boxing), getString(R.string.Tennis), getString(R.string.TableTennis),
                getString(R.string.MartialArts), getString(R.string.HouseChores),
                getString(R.string.MovingAroundOffice),
                getString(R.string.Shopping), getString(R.string.DailyActivity), getString(R.string.Aerobics),
                getString(R.string.WeightLifting), getString(R.string.Treadmill), getString(R.string.StairMill),
                getString(R.string.Elliptical), getString(R.string.Hiking), getString(R.string.Gardening),
                getString(R.string.Rollerblading), getString(R.string.Cricket), getString(R.string.Golf),
                getString(R.string.Volleyball), getString(R.string.Geocaching), getString(R.string.Shoveling),
                getString(R.string.Skiing), getString(R.string.Scootering), getString(R.string.Photowalking),
                getString(R.string.KettlebellTraining), getString(R.string.Bootcamp), getString(R.string.Gym),
                getString(R.string.Skating), getString(R.string.Hockey), getString(R.string.Swimming),
                getString(R.string.ChasingPokemons), getString(R.string.Badminton), getString(R.string.PickleBall),
                getString(R.string.Snowshoeing), getString(R.string.Sailing), getString(R.string.Kayaking),
                getString(R.string.Kidplay),
                getString(R.string.HomeImprovement), getString(R.string.YardWork), getString(R.string.StairClimbing),
                getString(R.string.Yoga), getString(R.string.Stretching), getString(R.string.Calisthenics),
                getString(R.string.StreetWorkout), getString(R.string.Plogging), getString(R.string.Crossfit),
                getString(R.string.FitnessGaming)
        };

        // sort options in alpha order
        Arrays.sort(activity_type);

        // top activities always shown first (most common)
        java.util.Set<String> topActivities = new java.util.LinkedHashSet<>(Arrays.asList(
                getString(R.string.Walking), getString(R.string.Running), getString(R.string.Cycling),
                getString(R.string.Gym), getString(R.string.Dancing), getString(R.string.Yoga),
                getString(R.string.Swimming), getString(R.string.Hiking),
                getString(R.string.DailyActivity), getString(R.string.WeightLifting)));

        for (String activity : topActivities) {
            activityChipGroup.addView(createActivityChip(activity));
        }
        for (String activity : activity_type) {
            if (!topActivities.contains(activity)) {
                activityChipGroupMore.addView(createActivityChip(activity));
            }
        }

        Button btnShowMoreActivities = findViewById(R.id.btn_show_more_activities);
        btnShowMoreActivities.setOnClickListener(v -> {
            boolean moreVisible = activityChipGroupMore.getVisibility() == View.VISIBLE;
            activityChipGroupMore.setVisibility(moreVisible ? View.GONE : View.VISIBLE);
            btnShowMoreActivities.setText(moreVisible
                    ? getString(R.string.show_more_activities)
                    : getString(R.string.show_fewer_activities));
        });

        // grab current selection for measure system
        String activeSystem = sharedPreferences.getString("activeSystem", getString(R.string.metric_system_ntt));
        // adjust units accordingly
        // init slider base config (valueFrom=0, stepSize=1, value=0 for all)
        for (Slider s : new Slider[]{heightSize, weightSize, bodyFat, waistSize, thighsSize, chestSize}) {
            s.setValueFrom(0f);
            s.setStepSize(1f);
        }
        if (activeSystem.equals(getString(R.string.metric_system_ntt))) {
            weightSizeUnit.setText(getString(R.string.kg_unit));
            heightSizeUnit.setText(getString(R.string.cm_unit));
            waistSizeUnit.setText(getString(R.string.cm_unit));
            chestSizeUnit.setText(getString(R.string.cm_unit));
            thighsSizeUnit.setText(getString(R.string.cm_unit));
            // metric slider ranges
            heightSize.setValueTo(250f);
            weightSize.setValueTo(300f);
            waistSize.setValueTo(200f);
            thighsSize.setValueTo(200f);
            chestSize.setValueTo(200f);
        } else {
            weightSizeUnit.setText(getString(R.string.lb_unit));
            heightSizeUnit.setText(getString(R.string.ft_unit));
            waistSizeUnit.setText(getString(R.string.in_unit));
            chestSizeUnit.setText(getString(R.string.in_unit));
            thighsSizeUnit.setText(getString(R.string.in_unit));
            // imperial slider ranges
            heightSize.setValueTo(96f);
            weightSize.setValueTo(660f);
            waistSize.setValueTo(79f);
            thighsSize.setValueTo(79f);
            chestSize.setValueTo(79f);
        }
        bodyFat.setValueTo(60f);
        // all sliders start at 0 (= not entered)
        for (Slider s : new Slider[]{heightSize, weightSize, bodyFat, waistSize, thighsSize, chestSize}) {
            s.setValue(0f);
        }

        // slider change listeners — update value badge
        heightSize.addOnChangeListener((s, v, f) ->
                heightSizeValue.setText(v > 0 ? String.format("%.0f", v) : "—"));
        weightSize.addOnChangeListener((s, v, f) ->
                weightSizeValue.setText(v > 0 ? String.format("%.0f", v) : "—"));
        bodyFat.addOnChangeListener((s, v, f) ->
                bodyFatValue.setText(v > 0 ? String.format("%.0f", v) : "—"));
        waistSize.addOnChangeListener((s, v, f) ->
                waistSizeValue.setText(v > 0 ? String.format("%.0f", v) : "—"));
        thighsSize.addOnChangeListener((s, v, f) ->
                thighsSizeValue.setText(v > 0 ? String.format("%.0f", v) : "—"));
        chestSize.addOnChangeListener((s, v, f) ->
                chestSizeValue.setText(v > 0 ? String.format("%.0f", v) : "—"));

        // measurements collapse/expand
        MaterialButton measurementsChevron = findViewById(R.id.measurements_chevron);
        measurementsChevron.setText("");
        boolean measurementsExpanded = sharedPreferences.getBoolean("measurementsExpanded", false);
        measurementsContent.setVisibility(measurementsExpanded ? View.VISIBLE : View.GONE);
        measurementsChevron.setRotation(measurementsExpanded ? 180f : 0f);
        LinearLayout measurementsHeader = findViewById(R.id.measurements_header);
        measurementsHeader.setOnClickListener(v -> {
            boolean nowExpanded = measurementsContent.getVisibility() != View.VISIBLE;
            measurementsContent.setVisibility(nowExpanded ? View.VISIBLE : View.GONE);
            ObjectAnimator.ofFloat(measurementsChevron, "rotation",
                            measurementsChevron.getRotation(), nowExpanded ? 180f : 0f)
                    .setDuration(200).start();
            sharedPreferences.edit().putBoolean("measurementsExpanded", nowExpanded).apply();
        });
        // The chevron is a MaterialButton and consumes the touch itself, so it never reaches the
        // header's listener. Delegate its click to the header so tapping the arrow toggles the
        // section just like tapping the title.
        measurementsChevron.setOnClickListener(v -> measurementsHeader.performClick());

        // tag chip input — add chip on IME Done or comma
        steemitPostTags.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                String tag = steemitPostTags.getText().toString().trim();
                if (!tag.isEmpty() && tagsChipGroup.getChildCount() < 10) {
                    addTagChip(tag);
                    steemitPostTags.setText("");
                }
                return true;
            }
            return false;
        });
        steemitPostTags.addTextChangedListener(new TextWatcher() {
            private boolean processing = false;

            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (processing) return;
                String text = s.toString();
                if (!text.contains(",") && !text.contains(" ")) return;
                processing = true;
                String[] tokens = text.split("[,\\s]+", -1);
                boolean endsWithDelimiter = text.length() > 0
                        && (text.charAt(text.length() - 1) == ','
                        || Character.isWhitespace(text.charAt(text.length() - 1)));
                String remaining = "";
                for (int i = 0; i < tokens.length; i++) {
                    String token = tokens[i].trim();
                    if (token.isEmpty()) continue;
                    if (i == tokens.length - 1 && !endsWithDelimiter) {
                        remaining = token;
                    } else if (tagsChipGroup.getChildCount() < 10) {
                        addTagChip(token);
                    }
                }
                steemitPostTags.setText(remaining);
                steemitPostTags.setSelection(remaining.length());
                processing = false;
            }
        });

        // initialise progress bar from any already-loaded content
        int initProgress = Math.min(steemitPostContent.getText().length() * 100 / min_char_count, 100);
        contentProgressBar.setProgress(initProgress);
        contentProgressBar.setIndicatorColor(initProgress >= 100
                ? getResources().getColor(R.color.actifitDarkGreen)
                : getResources().getColor(R.color.actifitRed));

        // popup display about min chat count requirement
        charInfo.setOnClickListener(view -> {

            AlertDialog.Builder dBuilder = ActifitDialog.builder(steemit_post_context);
            String msg = getString(R.string.min_content_requirement);
            AlertDialog pointer = dBuilder.setMessage(Html.fromHtml(msg))
                    .setTitle(getString(R.string.content_requirement))
                    .setCancelable(true)
                    .setNegativeButton(getString(R.string.close_button), (dialog, id) -> dialog.dismiss()).create();

            dBuilder.show();
            /*
             * pointer.getWindow().getAttributes().windowAnimations =
             * R.style.DialogAnimation;
             * pointer.getWindow().getDecorView().setBackground(getDrawable(R.drawable.
             * dialog_shape));
             * pointer.show();
             */
        });

        currentActivity = this;

        // capturing steemit post submission
        Button BtnSubmitSteemit = findViewById(R.id.post_to_steem_btn);
        BtnSubmitSteemit.setOnClickListener(arg0 -> ProcessPost());

        ScaleAnimation scaler = new ScaleAnimation(1f, 0.98f, 1f, 0.98f, Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f);
        scaler.setDuration(300);
        scaler.setRepeatMode(Animation.REVERSE);
        scaler.setRepeatCount(Animation.INFINITE);

        BtnSubmitSteemit.setAnimation(scaler);

        /* fixing scrollability of content within the post content section */

        steemitPostContent.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (v.getId() == R.id.steemit_post_text) {

                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    switch (event.getAction() & MotionEvent.ACTION_MASK) {
                        case MotionEvent.ACTION_UP:
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                            break;
                    }

                }
                return false;
            }
        });

        /*****************
         * Sync Implementation (Health Connect; Fitbit's legacy API is retired and its data now
         * reaches Health Connect, so there is nothing left to choose between)
         ****************/

        Button BtnSyncData = findViewById(R.id.sync_data);
        BtnSyncData.setOnClickListener(arg0 -> checkHealthConnectAndFetchSteps());

        focusTitle();

        healthConnectManager = new HealthConnectManager(this);

    }

    @Override
    public void onResume() {
        super.onResume();
        focusTitle();

    }

    void focusTitle() {
        if (steemitPostTitle != null) {
            steemitPostTitle.requestFocus();
        }
    }

    public void setMainVid(UploadedVideoModel vidEntry) {
        this.selVidEntry = vidEntry;
        // store in shared preferences a copy of the video to ensure we have access to
        // data if
        // user revisits this post later
        Gson gson = new Gson();
        String json = gson.toJson(vidEntry);

        SharedPreferences sharedPreferences = getSharedPreferences("actifitSets", MODE_PRIVATE);
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString(ComposerDraft.videoKey(accountUsername), json);
        editor.apply();
        showAttachedVideo();
    }

    void focusContent() {
        if (steemitPostContent != null && currentActivity != null) {
            currentActivity.runOnUiThread(() -> {
                steemitPostContent.requestFocus();
                if (nestedScrollView != null) {
                    nestedScrollView.scrollTo(0, steemitPostContent.getBottom());
                }
            });
        }
    }

    /**
     * What went wrong with the report request. Volley's network and server errors usually carry
     * no message, which showed an "Actifit Error" popup with no text at all. Use the bot's own
     * msg when it sent one. A server error (e.g. Heroku's 30 s router limit), a timeout or a
     * dropped connection can come after the post was already published, so say so instead of
     * inviting a duplicate post.
     */
    private String postErrorText(VolleyError error) {
        String text = getString(R.string.failed_post);
        boolean maybePosted;
        Log.d(MainActivity.TAG, "report post failed: " + error.getClass().getSimpleName());
        if (error.networkResponse != null) {
            try {
                String msg = new JSONObject(new String(error.networkResponse.data, java.nio.charset.StandardCharsets.UTF_8)).optString("msg");
                if (!msg.trim().isEmpty()) return msg;
            } catch (Exception ignored) {
                // not the bot's JSON (e.g. a proxy error page)
            }
            int status = error.networkResponse.statusCode;
            text += " (HTTP " + status + ")";
            if (status >= 500 && error.networkResponse.networkTimeMs < 3000) {
                // a 5xx this fast never reached a running server (e.g. Heroku H10/H14), as a
                // report takes several seconds to publish: nothing was posted, it's safe to retry
                return text + "\n\n" + getString(R.string.post_server_unavailable);
            }
            // a slow 5xx (e.g. Heroku's 30 s H12) may come after the report was published
            maybePosted = status >= 500;
        } else if (error instanceof TimeoutError) {
            text = getString(R.string.connection_timeout);
            maybePosted = true;
        } else {
            maybePosted = error instanceof NetworkError;   // includes NoConnectionError
        }
        return maybePosted ? text + "\n\n" + getString(R.string.post_may_have_published) : text;
    }

    /**
     * function handling the display of popup notification
     *
     * @param notification
     * @param permLink
     */
    void displayNotification(final String notification, final ActifitProgressDialog progress,
                             final Context context, final Activity currentActivity,
                             final String success, final String permLink) {
        // render result
        currentActivity.runOnUiThread(() -> {
            // hide the progressDialog
            try {
                if (progress != null && progress.isShowing()) {
                    progress.dismiss();
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            /*
             * spinner=findViewById(R.id.progressBar);
             * spinner.setVisibility(View.GONE);
             */

            final AlertDialog.Builder builder1 = ActifitDialog.builder(context);
            // never an empty error popup (an exception or a bot reply without a message)
            builder1.setMessage(notification == null || notification.trim().isEmpty() ? getString(R.string.failed_post) : notification);

            if (success.equals("success")) {
                // flag a successful post so MainActivity can prompt for the DHF vote on return
                context.getSharedPreferences("actifitSets", Context.MODE_PRIVATE)
                        .edit().putBoolean("dhfJustPosted", true).apply();
                if (ArenaHomeCard.inChallenge(context.getSharedPreferences("actifitSets", Context.MODE_PRIVATE)
                        .getString("actifitUser", ""))) {
                    builder1.setMessage(notification + "\n\n" + getString(R.string.arena_report_counts));
                }
                builder1.setIcon(getResources().getDrawable(R.drawable.success_icon));
                builder1.setTitle(getString(R.string.post_result_success_title));
                // tertiary (far left): view the post on the web
                builder1.setNeutralButton(getString(R.string.view_post_button),
                        (dialog, id) -> {

                            CustomTabsIntent.Builder builder = new CustomTabsIntent.Builder();

                            builder.setToolbarColor(getResources().getColor(R.color.actifitRed));

                            // animation for showing and closing screen
                            builder.setStartAnimations(steemit_post_context, R.anim.slide_in_right,
                                    R.anim.slide_out_left);

                            // animation for back button clicks
                            builder.setExitAnimations(steemit_post_context, android.R.anim.slide_in_left,
                                    android.R.anim.slide_out_right);

                            CustomTabsIntent customTabsIntent = builder.build();
                            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                            try {
                                customTabsIntent.launchUrl(steemit_post_context,
                                        Uri.parse(getString(R.string.actifit_url) + accountUsername + "/" + permLink));
                            } catch (Exception e) {
                                e.printStackTrace();
                            }
                            if (success.equals("success")) {
                                // close current screen
                                Log.d(MainActivity.TAG, ">>>Finish");
                                currentActivity.finish();
                            }
                            // dialog.cancel();
                        });

                // main action (right): share the post
                builder1.setPositiveButton(getString(R.string.share_post_button),
                        (dialog, id) -> {
                            // dialog.cancel();

                            Intent sharingIntent = new Intent(Intent.ACTION_SEND);
                            sharingIntent.setType("text/plain");
                            String shareSubject = getString(R.string.post_title);
                            String shareBody = getString(R.string.post_description);
                            shareBody += getString(R.string.post_title) + " " + getString(R.string.actifit_url)
                                    + accountUsername + "/" + permLink;

                            sharingIntent.putExtra(Intent.EXTRA_SUBJECT, shareSubject);
                            sharingIntent.putExtra(Intent.EXTRA_TEXT, shareBody);

                            PostSteemitActivity.this
                                    .startActivity(Intent.createChooser(sharingIntent, getString(R.string.share_via)));
                            if (success.equals("success")) {
                                // close current screen
                                Log.d(MainActivity.TAG, ">>>Finish");
                                currentActivity.finish();
                            }
                        });
            } else {
                builder1.setIcon(getResources().getDrawable(R.drawable.error_icon));
                builder1.setTitle(getString(R.string.post_result_error_title));
            }

            builder1.setCancelable(true);

            builder1.setNegativeButton(
                    getString(R.string.close_button),
                    new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int id) {
                            dialog.cancel();
                            if (success.equals("success")) {
                                // close current screen
                                Log.d(MainActivity.TAG, ">>>Finish");
                                currentActivity.finish();
                            }
                        }
                    });

            // create and display alert window
            try {
                AlertDialog alert11 = builder1.create();
                // alert11.show();
                builder1.show();
            } catch (Exception e) {
                // Log.e(MainActivity.TAG, e.getMessage());
            }
        });

        // finish();
    }

    private class PostSteemitRequest extends AsyncTask<String, Void, Void> {
        ActifitProgressDialog progress;
        private final Context context;
        private Activity currentActivity;

        public PostSteemitRequest(Context c, Activity currentActivity) {
            this.context = c;
            this.currentActivity = currentActivity;
        }

        protected void onPreExecute() {
            // create a new progress dialog to show action is underway
            progress = new ActifitProgressDialog(this.context);
            progress.setMessage(getString(R.string.sending_post));
            progress.show();
        }

        /*
         * protected void onPostExecute(Void result){
         * if (progress != null){
         * if (progress.isShowing()){
         * progress.hide();
         * }
         * }
         * }
         */
        protected Void doInBackground(String... params) {
            try {
                Log.d(MainActivity.TAG, "click");

                // disable button to prevent multiple clicks
                // arg0.setEnabled(false);

                // storing account data for simple reuse. Data is not stored anywhere outside
                // actifit App.
                final SharedPreferences[] sharedPreferences = {getSharedPreferences("actifitSets", MODE_PRIVATE)};
                final SharedPreferences.Editor[] editor = {sharedPreferences[0].edit()};
                // skip on spaces, upper case, and @ symbols to properly match steem username
                // patterns
                editor[0].putString("actifitUser", accountUsername
                        .trim().toLowerCase().replace("@", ""));
                editor[0].putString("actifitPst", accountPostingKey);
                editor[0].apply();

                // if (1==1) return null;

                // set proper target date
                Calendar mCalendar = Calendar.getInstance();

                if (yesterdayReport) {
                    // go back one day
                    mCalendar.add(Calendar.DATE, -1);
                }

                String targetDate = new SimpleDateFormat("yyyyMMdd").format(
                        mCalendar.getTime());

                // this runs only on live mode
                if (getString(R.string.test_mode).equals("off")) {
                    // make sure we have reached the min movement amount
                    if (parseInt(accountActivityCount) < min_step_limit) {
                        notification = getString(R.string.min_activity_not_reached) + " " +
                                NumberFormat.getNumberInstance(Locale.US).format(min_step_limit) + " "
                                + getString(R.string.not_yet);
                        displayNotification(notification, progress, context, currentActivity, "", "");

                        return null;
                    }

                    // make sure the post content has at least the min_char_count
                    if (finalPostContent.length() <= min_char_count) {
                        notification = getString(R.string.min_char_count_error)
                                + " " + min_char_count
                                + " " + getString(R.string.characters_plural_label);
                        displayNotification(notification, progress, context, currentActivity, "", "");

                        focusContent();

                        return null;
                    }

                    // make sure the user has not posted today already,
                    // and also avoid potential abuse of changing phone clock via comparing to older
                    // dates
                    if (LastPostDate.hasPostedSince(sharedPreferences[0], accountUsername, targetDate)) {
                        notification = getString(R.string.one_post_per_day_error);
                        displayNotification(notification, progress, context, currentActivity, "", "");
                        return null;
                    }

                    // let us check if user has selected activities yet
                    if (selectedActivityCount < 1) {
                        notification = getString(R.string.error_need_select_one_activity);
                        displayNotification(notification, progress, context, currentActivity, "", "");

                        // reset to enabled
                        // arg0.setEnabled(true);
                        return null;
                    }
                }

                // fetch hourly slot data for device and HC modes (Fitbit has none)
                String stepDataString = "";
                ArrayList<ActivitySlot> timeSlotActivity;
                if (healthConnectSyncDone == 1) {
                    timeSlotActivity = mStepsDBHelper.fetchHCDateTimeSlotActivity(targetDate);
                } else {
                    timeSlotActivity = mStepsDBHelper.fetchDateTimeSlotActivity(targetDate);
                }
                if (timeSlotActivity != null) {
                    for (int position = 0; position < timeSlotActivity.size(); position++) {
                        try {
                            String slotTime = (timeSlotActivity.get(position)).slot;
                            String slotEntryFormat = slotTime;
                            if (slotTime.length() < 4) {
                                slotEntryFormat = "0" + slotTime;
                            }
                            stepDataString += slotEntryFormat + (timeSlotActivity.get(position)).activityCount + "|";
                        } catch (Exception ex) {
                            Log.d(MainActivity.TAG, ex.toString());
                            ex.printStackTrace();
                        }
                    }
                }

                // GPS-verified route for the report date (additive only: one extra body line and
                // a new gps_verified field; no existing field or format changes)
                String postContent = finalPostContent;
                JSONObject gpsVerified = null;
                try {
                    GpsVerification.Result gps = GpsVerification.bestVerifiedRouteForDate(
                            mStepsDBHelper, parseInt(targetDate), healthConnectSyncDone == 1);
                    if (gps != null) {
                        // always English with a dot decimal (owner decision); km/mi per user setting
                        postContent = finalPostContent + "\n\n" + GpsVerification.postBodyLine(
                                gps.distanceMeters, Utils.isMetricSystem(PostSteemitActivity.this));
                        gpsVerified = new JSONObject();
                        gpsVerified.put("distance_m", Math.round(gps.distanceMeters));
                        gpsVerified.put("steps", gps.steps);
                        gpsVerified.put("route_min", gps.routeMinutes);
                    }
                } catch (Exception e) {
                    Log.e(MainActivity.TAG, "GPS verification failed", e);
                    postContent = finalPostContent;
                    gpsVerified = null;
                }

                // Health Connect workouts (additive only: one extra English body line and a new
                // "workouts" field). For the record only; rewards stay based on steps.
                JSONArray workoutsJson = null;
                List<WorkoutMapper.Workout> workouts = hcWorkouts;
                if (healthConnectSyncDone == 1 && workouts != null && !workouts.isEmpty()) {
                    try {
                        String workoutsLine = WorkoutMapper.postBodyLine(workouts);
                        JSONArray arr = WorkoutMapper.toJson(workouts);
                        if (workoutsLine != null && arr.length() > 0) {
                            postContent = postContent + "\n\n" + workoutsLine;
                            workoutsJson = arr;
                        }
                    } catch (Exception e) {
                        Log.e(MainActivity.TAG, "Adding workouts failed", e);
                        workoutsJson = null;
                    }
                }

                // prepare data to be sent along post
                final JSONObject data = new JSONObject();
                try {
                    // skip on spaces, upper case, and @ symbols to properly match steem username
                    // patterns
                    data.put("author", accountUsername
                            .trim().toLowerCase().replace("@", ""));
                    data.put("posting_key", accountPostingKey);
                    data.put("title", finalPostTitle);
                    // a video already in an earlier report can't go in this one: its permlink
                    // would make this post an edit of that report
                    if (selVidEntry != null && VideoUploadFragment.alreadyPosted(accountUsername, selVidEntry.permlink)) {
                        selVidEntry = null;
                        getSharedPreferences("actifitSets", MODE_PRIVATE).edit().remove(ComposerDraft.videoKey(accountUsername)).apply();
                        runOnUiThread(PostSteemitActivity.this::showAttachedVideo);
                    }
                    // the attached video plays at the top of the report
                    data.put("content", selVidEntry == null ? postContent
                            : ThreeSpeakVideo.withVideoAtTop(postContent, accountUsername,
                                    selVidEntry.permlink, selVidEntry.embed_url, selVidEntry.frame_url));
                    data.put("tags", finalPostTags);
                    data.put("step_count", accountActivityCount);
                    data.put("activity_type", selectedActivitiesVal);

                    /*
                     * if (fullAFITPayVal) {
                     * data.put("full_afit_pay", "on");
                     * }
                     */

                    data.put("height", heightVal);
                    data.put("weight", weightVal);
                    data.put("chest", chestVal);
                    data.put("waist", waistVal);
                    data.put("thighs", thighsVal);
                    data.put("bodyfat", bodyFatVal);

                    data.put("heightUnit", heightUnit);
                    data.put("weightUnit", weightUnit);
                    data.put("chestUnit", chestUnit);
                    data.put("waistUnit", waistUnit);
                    data.put("thighsUnit", thighsUnit);

                    data.put("appType", "Android");

                    // append detailed activity data
                    data.put("detailedActivity", stepDataString);

                    // GPS-verified route summary (new, additive field)
                    if (gpsVerified != null) {
                        data.put("gps_verified", gpsVerified);
                    }

                    // Health Connect workouts (new, additive field; never counts toward rewards)
                    if (workoutsJson != null) {
                        data.put("workouts", workoutsJson);
                    }

                    // appending security param values
                    data.put(getString(R.string.sec_param), getString(R.string.sec_param_val));

                    // append user timezone
                    /*
                     * Date dt = new Date();
                     * Calendar cal = Calendar.getInstance();
                     *
                     * TimeZone tz = cal.getTimeZone();
                     * tz.getRawOffset();
                     */
                    try {
                        TimeZone tz = TimeZone.getDefault();
                        Calendar cal = Calendar.getInstance(tz);
                        int offsetInMillis = tz.getOffset(cal.getTimeInMillis());

                        String offset = String.format("%02d:%02d", Math.abs(offsetInMillis / 3600000),
                                Math.abs((offsetInMillis / 60000) % 60));
                        offset = "GMT" + (offsetInMillis >= 0 ? "+" : "-") + offset;

                        data.put("timeZone", offset);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }

                    // grab app version number
                    try {
                        PackageInfo pInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
                        String version = pInfo.versionName;
                        data.put("appVersion", version);
                    } catch (PackageManager.NameNotFoundException e) {
                        e.printStackTrace();
                    }

                    // if this is a yesterday post, make sure to include this data
                    if (yesterdayReport) {
                        data.put("yesterdayReport", "1");
                    }

                    // also append the date used
                    data.put("activityDate", targetDate);

                    /**************************************/
                    // 3speak vid section
                    // Assuming vid is an instance of some class or object that has the specified
                    // properties
                    if (selVidEntry != null) {
                        try {
                            // 3Speak embed video: player link in the body, "video" in json_metadata,
                            // 3Speak's beneficiaries, and the 3Speak permlink as the post permlink
                            JSONObject video = ThreeSpeakVideo.metadata(accountUsername,
                                    selVidEntry.permlink, selVidEntry.embed_url,
                                    steemitPostTitle.getText().toString(), selVidEntry.duration,
                                    selVidEntry.thumbnail_url);
                            data.put("video", video.toString());
                            data.put("spkBenefic", ThreeSpeakVideo.beneficiaries());
                            data.put("spkPermlink", selVidEntry.permlink);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }

                    // also send out any additional beneficiaries
                    String extraBeneficList = sharedPreferences[0].getString("AdditionalBeneficiaries", "");
                    if (!extraBeneficList.isEmpty()) {
                        data.put("addBenefic", extraBeneficList);
                    }

                    Log.d("PostHive", extraBeneficList);

                    // if (true) return null;
                    /************************************/

                    // choose a charity if one is already selected before

                    sharedPreferences[0] = getSharedPreferences("actifitSets", MODE_PRIVATE);

                    final String currentCharity = (sharedPreferences[0].getString("selectedCharity", ""));

                    if (!currentCharity.equals("")) {
                        data.put("charity", currentCharity);
                    }

                    // append user ID
                    data.put("actifitUserID", sharedPreferences[0].getString("actifitUserID", ""));

                    // append data tracking source: Health Connect when synced, otherwise the user's mode
                    if (healthConnectSyncDone == 1) {
                        data.put("dataTrackingSource", getString(R.string.health_connect_tracking_ntt));
                    } else {
                        data.put("dataTrackingSource", sharedPreferences[0].getString("dataTrackingSystem",
                                getString(R.string.device_tracking_ntt)));
                    }
                    // append report STEEM payout type
                    data.put("reportSTEEMPayMode", sharedPreferences[0].getString("reportSTEEMPayMode", ""));

                } catch (JSONException e) {
                    e.printStackTrace();
                }

                // String inputLine;
                final String[] result = {""};
                // use test url only if testing mode is on
                String urlStr = getString(R.string.test_api_url);
                // if (getString(R.string.test_mode).equals("off")) {
                urlStr = getString(R.string.api_url_new);
                // }

                RequestQueue queue = ActifitQueue.scoped(getApplicationContext());

                JsonObjectRequest sendPostRequest = new JsonObjectRequest(Request.Method.POST, urlStr, data,
                        response -> {
                            // hide dialog
                            // progress.hide();
                            // Display the result
                            /*
                             * if (1==1) {
                             * throw new RuntimeException("This is an error message");
                             * }
                             */
                            try {
                                // check result of action
                                if (response.has("status") && response.getString("status").equals("success")) {
                                    notification = getString(R.string.success_post);

                                    // storing account data for simple reuse. Data is not stored anywhere outside
                                    // actifit App.
                                    sharedPreferences[0] = getSharedPreferences("actifitSets", MODE_PRIVATE);
                                    editor[0] = sharedPreferences[0].edit();
                                    LastPostDate.record(editor[0], accountUsername, targetDate);
                                    // also clear editor text content
                                    editor[0].remove(ComposerDraft.textKey(accountUsername));
                                    // and the attached video: it's in this report now
                                    editor[0].remove(ComposerDraft.videoKey(accountUsername));
                                    editor[0].apply();
                                    runOnUiThread(() -> {
                                        selVidEntry = null;
                                        showAttachedVideo();
                                    });
                                    result[0] = response.getString("status");
                                } else {
                                    // notification = getString(R.string.failed_post);
                                    notification = response.getString("msg");// result;
                                }

                                // display proper notification
                                String permlink = (response.has("permlink")) ? response.getString("permlink") : "";
                                displayNotification(notification, progress, context, currentActivity, result[0],
                                        permlink);

                            } catch (Exception e) {

                                // display proper notification
                                notification = getString(R.string.failed_post);
                                displayNotification(notification, progress, context, currentActivity, "", "");

                                Log.d(MainActivity.TAG, "Error connecting");
                                e.printStackTrace();
                            }
                        }, error -> {
                    // hide dialog
                    // progress.hide();
                    // actifitBalance.setText(getString(R.string.unable_fetch_afit_balance));
                    notification = postErrorText(error);
                    displayNotification(notification, progress, context, currentActivity, "", "");
                    error.printStackTrace();
                });

                // sent only once (no retries); 45 s is past Heroku's 30 s router limit, and a stalled
                // connection no longer leaves the "Sending" spinner up forever (0 meant no timeout)
                sendPostRequest.setRetryPolicy(new DefaultRetryPolicy(45000, 0, 1f));
                // Add balance request to be processed
                queue.add(sendPostRequest);

            } catch (Exception e) {

                // display proper notification
                // notification = getString(R.string.failed_post);
                // displayNotification(notification, progress, context, currentActivity, "");
                try {
                    displayNotification(e.getMessage(), progress, context, currentActivity, "", "");
                } catch (Exception inner) {
                    displayNotification("unknown error", progress, context, currentActivity, "", "");
                }
                Log.d(MainActivity.TAG, "Error connecting");
                e.printStackTrace();
            }
            return null;
        }
    }

    String currentCharityDisplayName = "";

    private void ProcessPost() {

        // only if we haven't synced Health Connect data, we need to grab new sensor data
        if (healthConnectSyncDone == 0) {
            int stepCount = 0;
            if (yesterdayReport) {
                stepCount = mStepsDBHelper.fetchYesterdayStepCount();
            } else {
                stepCount = mStepsDBHelper.fetchTodayStepCount();
            }
            // display step count while ensuring we don't display negative value if no steps
            // tracked yet
            stepCountContainer.setText(String.valueOf((stepCount < 0 ? 0 : stepCount)), TextView.BufferType.EDITABLE);
        } else {
            // need to check if a day has passed, to prevent posting again using same synced
            // data
            SharedPreferences sharedPreferences = getSharedPreferences("actifitSets", MODE_PRIVATE);

            // generating today's date
            Calendar mCalendar = Calendar.getInstance();
            // set date in title accordingly
            if (yesterdayReport) {
                mCalendar.add(Calendar.DATE, -1);
            }

            String targetDate = new SimpleDateFormat("yyyyMMdd").format(
                    mCalendar.getTime());

            String lastSyncDate = sharedPreferences.getString("healthConnectLastSyncDate", "");

            Log.d(MainActivity.TAG, ">>>>[Actifit]lastPostDate:" + lastSyncDate);
            Log.d(MainActivity.TAG, ">>>>[Actifit]currentDate:" + targetDate);
            if (!lastSyncDate.isEmpty()) {
                if (parseInt(lastSyncDate) < parseInt(targetDate)) {
                    notification = getString(R.string.need_sync_fitbit_again);
                    ActifitProgressDialog progress = new ActifitProgressDialog(steemit_post_context);
                    progress.setMessage(notification);
                    progress.show();
                    displayNotification(notification, progress, steemit_post_context, currentActivity, "", "");
                    return;
                }
            }

            EditText activityCount = findViewById(R.id.steemit_step_count);
            int trackedActivityCount = parseInt(activityCount.getText().toString());

            // store the returned activity count to the DB
            mStepsDBHelper.manualInsertStepsEntry(trackedActivityCount);

        }

        // we need to check first if we have a charity setup
        SharedPreferences sharedPreferences = getSharedPreferences("actifitSets", MODE_PRIVATE);

        final String currentCharity = sharedPreferences.getString("selectedCharity", "");
        currentCharityDisplayName = sharedPreferences.getString("selectedCharityDisplayName", "");

        // accountUsername = steemitUsername.getText().toString();
        // accountPostingKey = steemitPostingKey.getText().toString();
        accountActivityCount = stepCountContainer.getText().toString();
        finalPostTitle = steemitPostTitle.getText().toString();

        // collect selected activity chips from both groups
        StringBuilder selectedActivities = new StringBuilder();
        selectedActivityCount = 0;
        for (int i = 0; i < activityChipGroup.getChildCount(); i++) {
            Chip chip = (Chip) activityChipGroup.getChildAt(i);
            if (chip.isChecked()) {
                selectedActivityCount++;
                if (selectedActivities.length() > 0) selectedActivities.append(",");
                selectedActivities.append(chip.getText());
            }
        }
        for (int i = 0; i < activityChipGroupMore.getChildCount(); i++) {
            Chip chip = (Chip) activityChipGroupMore.getChildAt(i);
            if (chip.isChecked()) {
                selectedActivityCount++;
                if (selectedActivities.length() > 0) selectedActivities.append(",");
                selectedActivities.append(chip.getText());
            }
        }
        selectedActivitiesVal = selectedActivities.toString();

        finalPostContent = steemitPostContent.getText().toString();

        // videos from before the 3Speak embed service have no embed_url and can't be posted
        if (selVidEntry != null && (selVidEntry.embed_url == null || selVidEntry.embed_url.isEmpty())) {
            selVidEntry = null;
        }

        // turn any text still in the input into a chip (same cleanup, dedupe and 10-tag cap),
        // then collect tags from the chips
        String pendingTag = steemitPostTags.getText().toString().trim();
        if (!pendingTag.isEmpty() && tagsChipGroup.getChildCount() < 10) {
            addTagChip(pendingTag);
            steemitPostTags.setText("");
        }
        StringBuilder tags = new StringBuilder();
        for (int i = 0; i < tagsChipGroup.getChildCount(); i++) {
            Chip chip = (Chip) tagsChipGroup.getChildAt(i);
            if (tags.length() > 0) tags.append(",");
            tags.append(chip.getText());
        }
        finalPostTags = tags.toString();

        // collect measurement values from sliders (0 = not entered → empty string)
        heightVal = heightSize.getValue() > 0 ? String.format("%.0f", heightSize.getValue()) : "";
        weightVal = weightSize.getValue() > 0 ? String.format("%.0f", weightSize.getValue()) : "";
        chestVal = chestSize.getValue() > 0 ? String.format("%.0f", chestSize.getValue()) : "";
        waistVal = waistSize.getValue() > 0 ? String.format("%.0f", waistSize.getValue()) : "";
        thighsVal = thighsSize.getValue() > 0 ? String.format("%.0f", thighsSize.getValue()) : "";
        bodyFatVal = bodyFat.getValue() > 0 ? String.format("%.0f", bodyFat.getValue()) : "";

        heightUnit = heightSizeUnit.getText().toString();
        weightUnit = weightSizeUnit.getText().toString();
        chestUnit = chestSizeUnit.getText().toString();
        waistUnit = waistSizeUnit.getText().toString();
        thighsUnit = thighsSizeUnit.getText().toString();

        // make sure user has proper balance to earn AFIT rewards, and notify them
        // accordingly

        processPostFinal(currentCharity);
    }

    private void processPostFinal(String currentCharity) {
        if (!currentCharity.isEmpty()) {
            DialogInterface.OnClickListener dialogClickListener = (dialog, which) -> {
                switch (which) {
                    case DialogInterface.BUTTON_POSITIVE:
                        // go ahead posting
                        processPostMinRewards();
                        break;

                    case DialogInterface.BUTTON_NEGATIVE:
                        // cancel
                        break;
                }
            };

            AlertDialog.Builder builder = ActifitDialog.builder(steemit_post_context)
                    .setTitle(R.string.dialog_title_confirm);
            builder.setMessage(getString(R.string.current_workout_going_charity) + " "
                            + currentCharityDisplayName + " "
                            + getString(R.string.current_workout_settings_based))
                    .setPositiveButton(getString(R.string.yes_button), dialogClickListener)
                    .setNegativeButton(getString(R.string.no_button), dialogClickListener).show();
        } else {
            // connect to the server via a thread to prevent application hangup
            processPostMinRewards();
        }
    }

    // function handles confirming less than min rewards requirement
    private void processPostMinRewards() {
        // this runs only on live mode
        if (getString(R.string.test_mode).equals("off")) {
            // make sure we have reached the min movement amount
            if (parseInt(accountActivityCount) < min_reward_limit) {

                DialogInterface.OnClickListener dialogClickListener = new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        switch (which) {
                            case DialogInterface.BUTTON_POSITIVE:
                                // go ahead posting
                                new PostSteemitRequest(steemit_post_context, currentActivity).execute();
                                break;

                            case DialogInterface.BUTTON_NEGATIVE:
                                // cancel
                                break;
                        }
                    }
                };
                String notfMsg = getString(R.string.min_activity_not_reached) + " " +
                        NumberFormat.getNumberInstance(Locale.US).format(min_reward_limit) + " "
                        + getString(R.string.not_yet)
                        + " " + getString(R.string.for_rewards)
                        + " " + getString(R.string.confirm_proceed);
                AlertDialog.Builder builder = ActifitDialog.builder(steemit_post_context)
                        .setTitle(R.string.dialog_title_confirm);
                builder.setMessage(notfMsg)
                        .setPositiveButton(getString(R.string.yes_button), dialogClickListener)
                        .setNegativeButton(getString(R.string.no_button), dialogClickListener).show();
            } else {
                // connect to the server via a thread to prevent application hangup
                new PostSteemitRequest(steemit_post_context, currentActivity).execute();
            }
        } else {
            // connect to the server via a thread to prevent application hangup
            new PostSteemitRequest(steemit_post_context, currentActivity).execute();
        }
    }

    /**
     * Reads the report day's Health Connect workouts (empty unless "Show my workouts" is on) and
     * pre-selects the matching activity chips. The user can still change the selection; chips the
     * user unchecked earlier are left alone. A read for an older day/generation is ignored.
     */
    private void loadHcWorkouts(ZonedDateTime day) {
        final int generation = hcWorkoutsGeneration.incrementAndGet();
        hcWorkouts = null;
        healthConnectManager.readWorkouts(day).whenComplete((workouts, t) -> {
            if (t != null || workouts == null) return;
            if (workouts.isEmpty()) {
                // with "Show my workouts" on, say the day has none rather than staying silent
                if (HealthConnectManager.isShowWorkoutsEnabled(this)) {
                    runOnUiThread(() -> {
                        if (generation != hcWorkoutsGeneration.get() || isFinishing()) return;
                        Toast.makeText(this, R.string.hc_workouts_none_day, Toast.LENGTH_LONG).show();
                    });
                }
                return;
            }
            if (generation != hcWorkoutsGeneration.get()) return;
            runOnUiThread(() -> {
                if (generation != hcWorkoutsGeneration.get()) return;
                hcWorkouts = workouts;
                for (String key : WorkoutMapper.distinctKeys(workouts)) {
                    int id = getResources().getIdentifier(key, "string", getPackageName());
                    if (id == 0) continue;
                    autoCheckActivityChip(getString(id));
                }
            });
        });
    }

    /** Report date changed: drop the old day's workouts and the chips they checked. UI thread. */
    private void resetHcWorkouts() {
        hcWorkoutsGeneration.incrementAndGet();
        hcWorkouts = null;
        applyingWorkoutChips = true;
        try {
            for (String label : workoutAutoCheckedChips) {
                Chip chip = findActivityChip(label);
                if (chip != null) chip.setChecked(false);
            }
        } finally {
            applyingWorkoutChips = false;
        }
        workoutAutoCheckedChips.clear();
    }

    private void autoCheckActivityChip(String label) {
        if (workoutUserUncheckedChips.contains(label)) return;
        Chip chip = findActivityChip(label);
        if (chip == null || chip.isChecked()) return; // already picked (by the user or earlier)
        applyingWorkoutChips = true;
        try {
            chip.setChecked(true);
        } finally {
            applyingWorkoutChips = false;
        }
        workoutAutoCheckedChips.add(label);
    }

    private Chip findActivityChip(String label) {
        for (ChipGroup group : new ChipGroup[]{activityChipGroup, activityChipGroupMore}) {
            if (group == null) continue;
            for (int i = 0; i < group.getChildCount(); i++) {
                Chip chip = (Chip) group.getChildAt(i);
                if (label.contentEquals(chip.getText())) return chip;
            }
        }
        return null;
    }

    private Chip createActivityChip(String label) {
        Chip chip = new Chip(this);
        chip.setText(label);
        chip.setCheckable(true);
        chip.setChipBackgroundColor(ColorStateList.valueOf(
                getResources().getColor(R.color.md_theme_chipBackground)));
        chip.setOnCheckedChangeListener((c, isChecked) -> {
            ((Chip) c).setChipBackgroundColor(
                    ColorStateList.valueOf(isChecked
                            ? getResources().getColor(R.color.actifitRed)
                            : getResources().getColor(R.color.md_theme_chipBackground)));
            if (applyingWorkoutChips) return;
            // a user change takes the chip out of the workouts' hands
            String chipLabel = ((Chip) c).getText().toString();
            if (isChecked) {
                workoutUserUncheckedChips.remove(chipLabel);
            } else if (workoutAutoCheckedChips.contains(chipLabel)) {
                workoutUserUncheckedChips.add(chipLabel);
            }
            workoutAutoCheckedChips.remove(chipLabel);
        });
        return chip;
    }

    // Hive only accepts lowercase letters, digits and dashes in tags, so clean the input here
    // instead of letting the post carry a broken tag. Accents are folded (español -> espanol);
    // scripts with no Latin form end up empty and are dropped.
    static String sanitizeTag(String rawTag) {
        String tag = Normalizer.normalize(rawTag, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]", "")
                .replaceAll("-{2,}", "-");
        if (tag.length() > 24) tag = tag.substring(0, 24);
        return tag.replaceAll("^-+|-+$", "");
    }

    private void addTagChip(String rawTag) {
        String tag = sanitizeTag(rawTag);
        if (tag.isEmpty()) return;
        for (int i = 0; i < tagsChipGroup.getChildCount(); i++) {
            if (tag.equals(((Chip) tagsChipGroup.getChildAt(i)).getText().toString())) return;
        }

        Chip chip = new Chip(this);
        chip.setText(tag);
        chip.setCloseIconVisible(true);
        chip.setCheckable(false);
        chip.setChipBackgroundColor(ColorStateList.valueOf(
                getResources().getColor(R.color.md_theme_chipBackground)));
        chip.setOnCloseIconClickListener(v -> tagsChipGroup.removeView(chip));
        tagsChipGroup.addView(chip);
    }

    private void toggleEditorMode(boolean expand) {
        View cardTitle = findViewById(R.id.card_title);
        View cardDateSteps = findViewById(R.id.card_date_steps);
        View cardActivityType = findViewById(R.id.card_activity_type);
        View cardMeasurements = findViewById(R.id.card_measurements);
        View cardTags = findViewById(R.id.card_tags);
        View contentLabel = findViewById(R.id.steemit_post_content_lbl);
        View contentNote = findViewById(R.id.steemit_post_content_note);

        EditText postText = findViewById(R.id.steemit_post_text);
        Button expandBtn = findViewById(R.id.btn_expand_editor);

        int formVisibility = expand ? View.GONE : View.VISIBLE;
        cardTitle.setVisibility(formVisibility);
        cardDateSteps.setVisibility(formVisibility);
        cardActivityType.setVisibility(formVisibility);
        cardMeasurements.setVisibility(formVisibility);
        cardTags.setVisibility(formVisibility);
        contentLabel.setVisibility(formVisibility);
        contentNote.setVisibility(formVisibility);

        if (expand) {
            postText.setMaxLines(Integer.MAX_VALUE);
            nestedScrollView.post(() -> {
                int nsHeight = nestedScrollView.getHeight();
                View toolbarCard = (View) findViewById(R.id.btn_container).getParent();
                int overhead = toolbarCard.getHeight()
                        + findViewById(R.id.steemit_post_preview_lbl).getHeight()
                        + findViewById(R.id.md_view).getHeight()
                        + getResources().getDimensionPixelSize(R.dimen.spacing_md) * 3;
                int editorH = Math.max(nsHeight - overhead,
                        getResources().getDimensionPixelSize(R.dimen.spacing_md) * 20);
                ViewGroup.LayoutParams lp = postText.getLayoutParams();
                lp.height = editorH;
                postText.setLayoutParams(lp);
                postText.requestFocus();
                nestedScrollView.scrollTo(0, 0);
            });
        } else {
            ViewGroup.LayoutParams lp = postText.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            postText.setLayoutParams(lp);
            postText.setMaxLines(6);
            postText.setMinLines(1);
            nestedScrollView.post(() -> nestedScrollView.scrollTo(0, 0));
        }

        expandBtn.setText(expand ? "" : "");
    }

    private void checkHealthConnectAndFetchSteps() {
        if (healthConnectCheckRunning.getAndSet(true)) {
            Log.d(TAG, "Health Connect check is already running.");
            return;
        }

        if (!healthConnectManager.isHealthConnectAvailable()) {
            Toast.makeText(this, "Health Connect not available.", Toast.LENGTH_SHORT).show();
            healthConnectManager.installHealthConnect();
            healthConnectCheckRunning.set(false);
            return;
        }

        BuildersKt.launch(lifecycleCoroutineScope, Dispatchers.getDefault(), CoroutineStart.DEFAULT,
                (scope, continuation) -> {
                    try {
                        boolean hasPermissions = healthConnectManager.hasAllPermissions().get();
                        if (hasPermissions) {
                            ZonedDateTime day = yesterdayReport ? ZonedDateTime.now().minus(1, ChronoUnit.DAYS)
                                    : ZonedDateTime.now();
                            healthConnectManager.readAndPersistStepsData(day, mStepsDBHelper).whenComplete((steps, throwable) -> {
                                if (throwable != null) {
                                    Log.e(TAG, "Error reading steps from Health Connect", throwable);
                                    runOnUiThread(() -> Toast
                                            .makeText(PostSteemitActivity.this,
                                                    "Failed to fetch steps from Health Connect.", Toast.LENGTH_SHORT)
                                            .show());
                                } else {
                                    runOnUiThread(() -> {
                                        stepCountContainer.setText(String.valueOf(steps));
                                        healthConnectSyncDone = 1;
                                        loadHcWorkouts(day);

                                        // Store date of last sync to avoid improper use of older data
                                        SharedPreferences sharedPreferences = getSharedPreferences("actifitSets",
                                                MODE_PRIVATE);
                                        SharedPreferences.Editor editor = sharedPreferences.edit();
                                        Calendar mCalendar = Calendar.getInstance();

                                        // Make sure to use the correct date (today or yesterday)
                                        if (yesterdayReport) {
                                            mCalendar.add(Calendar.DATE, -1);
                                        }

                                        editor.putString("healthConnectLastSyncDate",
                                                new SimpleDateFormat("yyyyMMdd", Locale.US)
                                                        .format(mCalendar.getTime()));
                                        editor.apply();
                                        findViewById(R.id.sync_again_notice).setVisibility(View.GONE);
                                        Toast.makeText(PostSteemitActivity.this, R.string.steps_synced_from_health_connect, Toast.LENGTH_SHORT)
                                                .show();
                                        HealthConnectManager.maybeShowManualStepsNote(PostSteemitActivity.this);
                                    });
                                }
                                healthConnectCheckRunning.set(false);
                            });
                        } else {
                            hcRequestPermissionsLauncher.launch(healthConnectManager.permissions);
                            healthConnectCheckRunning.set(false);
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error during Health Connect permission check or data read.", e);
                        healthConnectCheckRunning.set(false);
                    }
                    return Unit.INSTANCE;
                });
    }

    private List<ChatMessage> aiChatHistory = new ArrayList<>();
    private boolean aiRequestInFlight = false;
    private void showAiPopup() {
        AlertDialog.Builder builder = ActifitDialog.builder(this);
        View dialogView = getLayoutInflater().inflate(R.layout.ai_popup, null);
        builder.setView(dialogView);

        EditText aiInputText = dialogView.findViewById(R.id.ai_input_text);
        ImageButton btnQuery = dialogView.findViewById(R.id.btn_query);
        ProgressBar loadingIndicator = dialogView.findViewById(R.id.ai_loading_indicator);
        RecyclerView chatRecyclerView = dialogView.findViewById(R.id.chat_recycler_view);
        Button btnAccept = dialogView.findViewById(R.id.btn_accept);
        Button btnClose = dialogView.findViewById(R.id.btn_close);

        ChatAdapter chatAdapter = new ChatAdapter(aiChatHistory);
        chatRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        chatRecyclerView.setAdapter(chatAdapter);

        boolean hasAiResponse = false;
        for (int i = aiChatHistory.size() - 1; i >= 0; i--) {
            if (!aiChatHistory.get(i).isUser() && !aiChatHistory.get(i).getText().isEmpty()) {
                hasAiResponse = true;
                break;
            }
        }

        btnAccept.setEnabled(hasAiResponse);
        btnAccept.setAlpha(hasAiResponse ? 1f : 0.5f);

        // If a request from a previous popup instance is still in flight, reflect
        // that in this popup's UI immediately rather than looking idle.
        if (aiRequestInFlight) {
            loadingIndicator.setVisibility(View.VISIBLE);
            btnQuery.setEnabled(false);
        }

        AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        dialog.show();

        // Holds the cancellable handle for whatever request is currently running,
        // so closing the popup can genuinely cancel it rather than merely guard
        // against touching stale UI.
        final AiService.CancellableRequest[] activeRequest = {null};
        dialog.setOnDismissListener(d -> {
            if (activeRequest[0] != null) {
                activeRequest[0].cancel();
                activeRequest[0] = null;
                aiRequestInFlight = false;
                if (!aiChatHistory.isEmpty() && aiChatHistory.get(aiChatHistory.size() - 1).isUser()) {
                    aiChatHistory.remove(aiChatHistory.size() - 1);
                }
            }
        });

        Runnable[] sendRequest = new Runnable[1];
        sendRequest[0] = () -> {
            if (aiRequestInFlight) return;
            aiRequestInFlight = true;
            loadingIndicator.setVisibility(View.VISIBLE);
            btnQuery.setEnabled(false);

            AiService aiService = new AiService(PostSteemitActivity.this);
            activeRequest[0] = aiService.generateChatResponse(aiChatHistory, new AiService.TextResponseCallback() {
                @Override
                public void onSuccess(String result) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        aiRequestInFlight = false;
                        activeRequest[0] = null;
                        loadingIndicator.setVisibility(View.GONE);
                        btnQuery.setEnabled(true);
                        if (!result.isEmpty()) {
                            aiChatHistory.add(new ChatMessage(ChatMessage.ROLE_AI, result));
                            chatAdapter.notifyItemInserted(aiChatHistory.size() - 1);
                            chatRecyclerView.scrollToPosition(aiChatHistory.size() - 1);
                            btnAccept.setEnabled(true);
                            btnAccept.setAlpha(1f);
                        }
                    });
                }

                @Override
                public void onFailure(String errorMessage) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        aiRequestInFlight = false;
                        activeRequest[0] = null;
                        loadingIndicator.setVisibility(View.GONE);
                        btnQuery.setEnabled(true);
                        // Don't add errors to chat history: keeps a stale error from being
                        // inserted into the post later, and keeps errors out of what gets
                        // replayed to the model on subsequent requests.
                        final ChatMessage pendingTurn = aiChatHistory.isEmpty() ? null
                                : aiChatHistory.get(aiChatHistory.size() - 1);
                        Snackbar snackbar = Snackbar.make(dialogView, errorMessage, Snackbar.LENGTH_LONG)
                                .setAction(R.string.retry_action, retryView -> sendRequest[0].run());
                        snackbar.addCallback(new Snackbar.Callback() {
                            @Override
                            public void onDismissed(Snackbar transientBottomBar, int event) {
                                if (event == DISMISS_EVENT_ACTION) return; // user tapped Retry
                                // Dismissed by timeout/swipe without retrying: drop the
                                // orphaned pending user turn by identity (not position),
                                // since a new message may already be in flight above it.
                                if (pendingTurn != null && pendingTurn.isUser()) {
                                    int idx = aiChatHistory.indexOf(pendingTurn);
                                    if (idx >= 0) {
                                        aiChatHistory.remove(idx);
                                        chatAdapter.notifyItemRemoved(idx);
                                    }
                                }
                            }
                        });
                        snackbar.show();
                    });
                }
            });
        };

        btnQuery.setOnClickListener(v -> {
            if (aiRequestInFlight) return;
            String userText = aiInputText.getText().toString().trim();
            if (userText.isEmpty()) {
                return;
            }

            aiChatHistory.add(new ChatMessage(ChatMessage.ROLE_USER, userText));
            chatAdapter.notifyItemInserted(aiChatHistory.size() - 1);
            chatRecyclerView.scrollToPosition(aiChatHistory.size() - 1);
            aiInputText.setText("");

            sendRequest[0].run();
        });

        btnAccept.setOnClickListener(v -> {
            // Insert the most recent AI reply at the current cursor position
            // (or at the end if the field was never focused / has no selection).
            for (int i = aiChatHistory.size() - 1; i >= 0; i--) {
                if (!aiChatHistory.get(i).isUser() && !aiChatHistory.get(i).getText().isEmpty()) {
                    String aiText = aiChatHistory.get(i).getText();
                    Editable editable = steemitPostContent.getText();
                    int start = steemitPostContent.getSelectionStart();
                    int end = steemitPostContent.getSelectionEnd();
                    if (start < 0 || end < 0) {
                        start = editable.length();
                        end = editable.length();
                    } else {
                        int tempStart = Math.min(start, end);
                        end = Math.max(start, end);
                        start = tempStart;
                    }
                    editable.replace(start, end, aiText);
                    steemitPostContent.setSelection(start + aiText.length());
                    break;
                }
            }
            dialog.dismiss();
        });

        btnClose.setOnClickListener(v -> dialog.dismiss());
    }
}
