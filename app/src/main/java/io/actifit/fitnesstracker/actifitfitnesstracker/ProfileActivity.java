package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.browser.customtabs.CustomTabsIntent;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.JsonObjectRequest;
import com.airbnb.lottie.LottieAnimationView;
import com.airbnb.lottie.LottieDrawable;
import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import de.hdodenhof.circleimageview.CircleImageView;

/**
 * The "Living Fitness Identity" — a native profile screen replacing the web CustomTab.
 *
 * Centrepiece is the {@link AuraView} companion: an energy aura whose arc = today's goal
 * progress and whose tier (colour/glow/pulse) reflects the user's vitality — driven by the
 * streak for the logged-in user, and by rank for other users.
 *
 * Launch with an optional string extra {@link #EXTRA_USERNAME}; when absent (or equal to the
 * logged-in user) it renders the viewer's own profile from local step data.
 */
public class ProfileActivity extends BaseActivity {

    public static final String EXTRA_USERNAME = "username";
    /** Boolean: open scrolled to the badges (the dashboard card, a badge notification). */
    public static final String EXTRA_SHOW_BADGES = "show_badges";

    /** The logged-in user's profile, scrolled to the badges (claim buttons). */
    public static android.content.Intent badgesIntent(android.content.Context ctx) {
        return new android.content.Intent(ctx, ProfileActivity.class).putExtra(EXTRA_SHOW_BADGES, true);
    }

    private static final int DAILY_GOAL = 10000;
    private static final int ACTIVE_THRESHOLD = 5000;
    // activity-ring goals + derivation factors (distance/calories derived from steps for now)
    private static final float DIST_GOAL_KM = 8f;
    private static final float CAL_GOAL = 500f;
    private static final float STRIDE_M = 0.762f;      // avg stride, steps → distance
    private static final float KCAL_PER_STEP = 0.04f;  // rough steps → calories

    private AuraView auraView;
    private LottieAnimationView profileAnimal;
    private CircleImageView avatar;
    private TextView tierLabel, usernameTv, subtitleTv, metricsLegend;
    private TextView tile1Value, tile1Label, tile2Value, tile2Label, tile3Value, tile3Label;
    private LinearLayout recentContainer;
    private TextView recentEmpty;
    private Button shareButton;

    private RequestQueue queue;
    private String username;
    private boolean isSelf;
    private SharedPreferences prefs;

    private TextView companionHint;
    private int companionIndex = 0;
    // another user's own pick, read from the bot: it beats the sport-derived guess
    private boolean serverPick = false;

    // aura state assembled from possibly-async sources
    private float auraStepsFrac = 0f;
    private float auraDistFrac = 0f;
    private float auraCalFrac = 0f;
    private int auraLevel = 0;
    private boolean auraWilting = false;

    // kept for the share card
    private int shareSteps = 0;
    private String shareRank = "0";

    // profile badges: held ids (null until known), eligibility (own profile), claim in flight
    private java.util.Set<String> badgesHeld;
    // server-checked badges (wave 1): catalog for names/art, own progress for the entry's count
    private BadgeWave.Catalog waveCatalog;
    private BadgeWave.Progress waveProgress;
    // the bot's /badgeClaimable list (own profile); null until read, or when it failed
    private BadgeWave.Claimable waveClaimable;
    private boolean waveScreenOpened;
    private boolean scrollToBadges;
    private BadgeLogic.Eligibility badgesEligibility = new BadgeLogic.Eligibility();
    // claims (possibly started by an earlier profile screen) whose reply this screen handles
    private final java.util.Set<String> awaitedClaims = new java.util.HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        auraView = findViewById(R.id.aura_view);
        profileAnimal = findViewById(R.id.profile_animal);
        avatar = findViewById(R.id.profile_avatar);
        // the animated animal is the hero in the ring centre, so the canvas emoji is off here;
        // the avatar becomes a small identity badge nudged to the lower-right of the rings
        auraView.setShowAnimal(false);
        float badgeOffset = 74f * getResources().getDisplayMetrics().density;
        avatar.setTranslationX(badgeOffset);
        avatar.setTranslationY(badgeOffset);
        tierLabel = findViewById(R.id.tier_label);
        usernameTv = findViewById(R.id.profile_username);
        subtitleTv = findViewById(R.id.profile_subtitle);
        metricsLegend = findViewById(R.id.metrics_legend);
        tile1Value = findViewById(R.id.tile1_value);
        tile1Label = findViewById(R.id.tile1_label);
        tile2Value = findViewById(R.id.tile2_value);
        tile2Label = findViewById(R.id.tile2_label);
        tile3Value = findViewById(R.id.tile3_value);
        tile3Label = findViewById(R.id.tile3_label);
        recentContainer = findViewById(R.id.recent_activity_container);
        recentEmpty = findViewById(R.id.recent_activity_empty);
        shareButton = findViewById(R.id.btn_share_card);
        companionHint = findViewById(R.id.companion_hint);

        findViewById(R.id.back_button).setOnClickListener(v -> finish());

        prefs = getSharedPreferences("actifitSets", MODE_PRIVATE);
        String loggedInUser = prefs.getString("actifitUser", "");

        username = getIntent().getStringExtra(EXTRA_USERNAME);
        if (username == null || username.trim().isEmpty()) {
            username = loggedInUser;
        }
        username = username.trim().toLowerCase(Locale.ROOT).replace("@", "");
        isSelf = !username.isEmpty() && username.equalsIgnoreCase(loggedInUser);
        scrollToBadges = isSelf && savedInstanceState == null
                && getIntent().getBooleanExtra(EXTRA_SHOW_BADGES, false);

        // the logged-in user picks and keeps their companion; other users get a stable
        // element derived from their name so their identity is consistent across sessions
        companionIndex = CompanionUtil.resolveCompanion(prefs, username, isSelf);
        auraView.setCompanion(companionIndex);

        usernameTv.setText("@" + username);
        loadAvatar();

        queue = ActifitQueue.scoped(this);
        showHolidaySnow();

        if (isSelf) {
            bindSelfStats();
            shareButton.setVisibility(View.VISIBLE);
            shareButton.setOnClickListener(v -> shareCard());
            companionHint.setVisibility(View.VISIBLE);
            View.OnClickListener pick = v -> showCompanionPicker();
            auraView.setOnClickListener(pick);
            companionHint.setOnClickListener(pick);
            CompanionApi.syncSelf(this, username, true, this::reloadOwnCompanion);
        } else {
            setupFriendButton();
            loadMutualFriends();
            loadOtherCompanion();
        }
        loadBadges();
        loadWaveBadges();
        loadArenaBadges();

        updateAura();
        fetchRank();
        fetchRecentActivity();
    }

    private void showCompanionPicker() {
        int count = AuraView.companionCount();
        CharSequence[] items = new CharSequence[count];
        for (int i = 0; i < count; i++) {
            items[i] = AuraView.companionEmoji(i) + "  " + AuraView.companionName(i);
        }
        ActifitDialog.builder(this)
                .setTitle(R.string.profile_companion_picker_title)
                .setSingleChoiceItems(items, companionIndex, (dialog, which) -> {
                    companionIndex = which;
                    CompanionApi.pick(this, username, which);
                    auraView.setCompanion(which);
                    updateAura();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel_button, null)
                .show();
    }

    private void reloadOwnCompanion() {
        if (isFinishing() || isDestroyed()) return;
        companionIndex = CompanionUtil.resolveCompanion(prefs, username, true);
        auraView.setCompanion(companionIndex);
        updateAura();
    }

    private void loadOtherCompanion() {
        CompanionApi.fetch(this, username, (ok, companion) -> {
            if (companion == null || isFinishing() || isDestroyed()) return;
            serverPick = true;
            companionIndex = companion;
            auraView.setCompanion(companionIndex);
            updateAura();
        });
    }

    private void loadAvatar() {
        String url = getString(R.string.hive_image_host_url).replace("USERNAME", username);
        Glide.with(this)
                .load(url)
                .placeholder(R.drawable.default_pic)
                .error(R.drawable.default_pic)
                .into(avatar);
    }

    private void updateAura() {
        if (auraView != null) {
            auraView.setActivityRings(auraStepsFrac, auraDistFrac, auraCalFrac, auraLevel, auraWilting);
        }
        updateCompanionAnimal();
        tierLabel.setText(getString(R.string.profile_tier_element,
                AuraView.companionEmoji(companionIndex),
                AuraView.companionName(companionIndex),
                AuraView.tierName(auraLevel)));
        tierLabel.setTextColor(AuraView.companionColor(companionIndex));
    }

    // real Health Connect distance (km) for today, or -1 to derive. Only for the logged-in
    // user while in HC mode, with fresh (today's) metrics cached by TrackingManager.
    private float realHcDistanceKm() {
        if (!isSelf || !hcMetricsFresh()) return -1f;
        float dM = prefs.getFloat("hcTodayDistanceM", -1f);
        return dM >= 0 ? dM / 1000f : -1f;
    }

    private float realHcKcal() {
        if (!isSelf || !hcMetricsFresh()) return -1f;
        return prefs.getFloat("hcTodayKcal", -1f);
    }

    private boolean hcMetricsFresh() {
        boolean hcMode = getString(R.string.health_connect_tracking_ntt)
                .equals(prefs.getString("dataTrackingSystem", ""));
        String today = new SimpleDateFormat("yyyyMMdd", Locale.ENGLISH).format(new Date());
        return hcMode && today.equals(prefs.getString("hcMetricsDate", ""));
    }

    // compute the three activity-ring fractions + legend. Real HC distance/calories are used
    // when provided (>= 0); otherwise they're derived from steps.
    private void computeMetrics(int steps, float realDistanceKm, float realKcal) {
        float distKm = (realDistanceKm >= 0) ? realDistanceKm : steps * STRIDE_M / 1000f;
        float cal = (realKcal >= 0) ? realKcal : steps * KCAL_PER_STEP;
        auraStepsFrac = steps / (float) Utils.getDailyStepGoal(this);
        auraDistFrac = distKm / DIST_GOAL_KM;
        auraCalFrac = cal / CAL_GOAL;
        // honor the user's measurement system (metric km / US miles) for the legend distance
        boolean metric = Utils.isMetricSystem(this);
        float distDisplay = metric ? distKm : distKm / 1.609344f;
        String distToken = String.format(Locale.getDefault(), "%.1f %s", distDisplay, metric ? "km" : "mi");
        metricsLegend.setText(getString(R.string.profile_metrics_legend,
                compact(steps),
                distToken,
                String.valueOf(Math.round(cal))));
    }

    // drive the animated hero animal: swap the Lottie on companion change, grow it with tier,
    // and slow it to a tired crawl when wilting
    private void updateCompanionAnimal() {
        if (profileAnimal == null) return;
        String asset = AuraView.companionLottieAsset(companionIndex);
        if (!asset.equals(profileAnimal.getTag())) {
            profileAnimal.setTag(asset);
            profileAnimal.setAnimation(asset);
            profileAnimal.setRepeatCount(LottieDrawable.INFINITE);
            profileAnimal.playAnimation();
        }
        float scale = 0.75f + 0.07f * auraLevel; // grows Couch → Champion
        profileAnimal.setScaleX(scale);
        profileAnimal.setScaleY(scale);
        profileAnimal.setSpeed(auraWilting ? 0.3f : 1f);
        profileAnimal.setAlpha(auraWilting ? 0.55f : 1f);
    }

    // compact large numbers so tiles never overflow: 15,322 · 392K · 1.2M
    private String compact(long n) {
        if (n < 100000) return NumberFormat.getInstance().format(n);
        if (n < 1000000) return Math.round(n / 1000.0) + "K";
        return String.format(Locale.getDefault(), "%.1fM", n / 1000000.0);
    }

    // ── Self (logged-in) profile from local step data ────────────────────────────

    private void bindSelfStats() {
        StepsDBHelper db = new StepsDBHelper(this);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd", Locale.ENGLISH);

        int todaySteps = Math.max(0, db.fetchStepCountByDate(sdf.format(new Date())));
        int streak = computeStreak(db, sdf);

        Map<String, Integer> byDate = collectAllDailySteps(db);
        long lifetime = 0;
        int best = 0;
        for (int steps : byDate.values()) {
            lifetime += steps;
            if (steps > best) best = steps;
        }

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        auraWilting = CompanionUtil.isWilting(streak, todaySteps, hour);

        shareSteps = todaySteps;
        computeMetrics(todaySteps, realHcDistanceKm(), realHcKcal());
        auraLevel = CompanionUtil.levelFromStreak(streak);
        updateAura();

        // when the streak is at risk, turn the companion hint into a loss-aversion nudge
        if (auraWilting) {
            int remaining = Math.max(0, CompanionUtil.ACTIVE_THRESHOLD - todaySteps);
            companionHint.setText(getString(R.string.profile_streak_at_risk, compact(remaining), streak));
            companionHint.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.md_theme_warning));
        }

        tile1Value.setText(compact(todaySteps));
        tile1Label.setText(R.string.profile_stat_today);
        tile2Value.setText(String.valueOf(streak));
        tile2Label.setText(R.string.profile_stat_streak);
        tile3Value.setText(compact(lifetime));
        tile3Label.setText(R.string.profile_stat_lifetime);
    }

    // replicates MainActivity.updateStreakStrip streak logic (>= 5000 steps, today in progress)
    private int computeStreak(StepsDBHelper db, SimpleDateFormat sdf) {
        int todaySteps = db.fetchStepCountByDate(sdf.format(new Date()));
        int startDaysBack = (todaySteps >= ACTIVE_THRESHOLD) ? 0 : 1;
        int streak = 0;
        for (int daysBack = startDaysBack; daysBack <= 366; daysBack++) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DATE, -daysBack);
            int steps = db.fetchStepCountByDate(sdf.format(cal.getTime()));
            if (steps >= ACTIVE_THRESHOLD) {
                streak++;
            } else {
                break;
            }
        }
        return streak;
    }

    // merge the mode-specific summary tables, keeping the max per date to avoid double counting
    private Map<String, Integer> collectAllDailySteps(StepsDBHelper db) {
        Map<String, Integer> byDate = new HashMap<>();
        mergeEntries(byDate, db.readStepsEntries());
        mergeEntries(byDate, db.readHCStepsEntries());
        mergeEntries(byDate, db.readFitbitStepsEntries());
        return byDate;
    }

    private void mergeEntries(Map<String, Integer> byDate, ArrayList<DateStepsModel> entries) {
        if (entries == null) return;
        for (DateStepsModel m : entries) {
            if (m == null || m.mDate == null) continue;
            Integer existing = byDate.get(m.mDate);
            if (existing == null || m.mStepCount > existing) {
                byDate.put(m.mDate, m.mStepCount);
            }
        }
    }

    // ── Rank (both self and other users) ─────────────────────────────────────────

    private void fetchRank() {
        String url = Utils.apiUrl(this) + getString(R.string.user_rank_api_url) + username;
        JsonObjectRequest request = new JsonObjectRequest(Request.Method.GET, url, null,
                response -> {
                    String rank = response.optString("user_rank", "0");
                    shareRank = rank;
                    subtitleTv.setText(getString(R.string.profile_subtitle_rank, rank));
                    if (!isSelf) {
                        // other users: the aura tier comes from rank
                        auraLevel = CompanionUtil.levelFromRank(rank);
                        updateAura();
                        tile2Value.setText(rank);
                        tile2Label.setText(R.string.profile_stat_rank);
                    }
                },
                error -> { /* leave subtitle blank on failure */ });
        queue.add(request);
    }

    // ── Recent activity list (both) + other-user aura fill ───────────────────────

    private void fetchRecentActivity() {
        String url = Utils.apiUrl(this) + getString(R.string.tracked_activity_api_url) + username;
        JsonArrayRequest request = new JsonArrayRequest(Request.Method.GET, url, null,
                this::bindRecentActivity,
                error -> showNoActivity());
        queue.add(request);
    }

    private void bindRecentActivity(JSONArray posts) {
        recentContainer.removeAllViews();
        if (posts == null || posts.length() == 0) {
            showNoActivity();
            if (!isSelf) {
                tile3Value.setText("0");
                tile3Label.setText(R.string.profile_stat_posts);
            }
            return;
        }
        recentEmpty.setVisibility(View.GONE);

        NumberFormat nf = NumberFormat.getInstance();
        int rows = Math.min(posts.length(), 12);
        int latestSteps = -1;
        Map<String, Integer> typeCounts = new HashMap<>();

        for (int i = 0; i < rows; i++) {
            JSONObject post = posts.optJSONObject(i);
            if (post == null) continue;
            JSONObject meta = post.optJSONObject("json_metadata");

            int steps = firstIntFromMeta(meta, "step_count");
            String type = firstStringFromMeta(meta, "activity_type");
            String dateStr = firstStringFromMeta(meta, "activityDate");
            String author = post.optString("author", username);
            String permlink = post.optString("permlink", "");

            if (latestSteps < 0 && steps >= 0) latestSteps = steps;
            if (type != null && !type.isEmpty()) {
                Integer c = typeCounts.get(type);
                typeCounts.put(type, c == null ? 1 : c + 1);
            }

            addActivityRow(author, permlink, type, dateStr, steps, nf);
        }

        // pick the spirit animal from the user's most-reported activity type
        applySportCompanion(dominantKey(typeCounts));

        if (!isSelf) {
            // other users: aura arc fill comes from their latest report
            if (latestSteps >= 0) {
                computeMetrics(latestSteps, -1f, -1f);
                updateAura();
                tile1Value.setText(compact(latestSteps));
                tile1Label.setText(R.string.profile_stat_latest);
            }
            tile3Value.setText(String.valueOf(posts.length()));
            tile3Label.setText(R.string.profile_stat_posts);
        }
    }

    private void addActivityRow(String author, String permlink, String type, String dateStr,
                                int steps, NumberFormat nf) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padV = dp(12);
        row.setPadding(0, padV, 0, padV);
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(outValueSelectableBackground());

        TextView left = new TextView(this);
        LinearLayout.LayoutParams leftLp =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        left.setLayoutParams(leftLp);
        String typeLabel = (type == null || type.isEmpty()) ? getString(R.string.profile_stat_today) : type;
        left.setText(getString(R.string.profile_activity_row, typeLabel, formatDate(dateStr)));
        left.setTextColor(getColorCompat(R.color.md_theme_onSurface));

        TextView right = new TextView(this);
        right.setText(steps >= 0 ? nf.format(steps) : "—");
        right.setTextColor(getColorCompat(R.color.md_theme_primary));
        right.getPaint().setFakeBoldText(true);

        row.addView(left);
        row.addView(right);

        if (!permlink.isEmpty()) {
            String postUrl = MainActivity.ACTIFIT_CORE_URL + "/@" + author + "/" + permlink;
            row.setOnClickListener(v -> openUrl(postUrl));
        }

        recentContainer.addView(row);

        View sep = new View(this);
        sep.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        sep.setBackgroundColor(getColorCompat(R.color.md_theme_separator));
        recentContainer.addView(sep);
    }

    private String dominantKey(Map<String, Integer> counts) {
        String best = null;
        int bestVal = -1;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() > bestVal) {
                bestVal = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    // set the companion from the user's dominant sport; the logged-in user's explicit pick wins
    private void applySportCompanion(String dominantActivity) {
        if (dominantActivity == null) return;
        int sportIdx = CompanionUtil.animalForActivity(dominantActivity);
        if (isSelf) {
            // cache for the dashboard header; only change the shown animal if not explicitly picked
            prefs.edit().putInt(CompanionUtil.PREF_COMPANION_AUTO, sportIdx).apply();
            if (prefs.contains(CompanionUtil.PREF_COMPANION)) return;
        } else if (serverPick) {
            return;
        }
        companionIndex = sportIdx;
        auraView.setCompanion(companionIndex);
        updateAura();
    }

    private void showNoActivity() {
        if (recentContainer.getChildCount() == 0) {
            recentEmpty.setVisibility(View.VISIBLE);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────────

    private boolean holidayGadget, snowGlobe;
    private int holidayAnswers;

    /**
     * Holiday look (#78, iOS parity): snow over the hero while a seasonal gadget or the Snow Globe
     * is active; with the Snow Globe it falls inside a glass globe. The two answers arrive
     * separately; as on iOS, the look waits for both, so a
     * seasonal frame never flashes before the Snow Globe replaces it.
     */
    private void showHolidaySnow() {
        if (findViewById(R.id.profile_snowfall) == null) return;
        HolidayTheme.check(this, queue, username, festive -> {
            holidayGadget = festive;
            onHolidayAnswer();
        });
        HolidayTheme.checkCosmetic(this, queue, username, HolidayTheme.SNOW_GLOBE, on -> {
            snowGlobe = on;
            onHolidayAnswer();
        });
    }

    private void onHolidayAnswer() {
        if (++holidayAnswers < 2 || isFinishing() || isDestroyed()) return;
        applyHolidayLook();
    }

    private void applyHolidayLook() {
        HolidayTheme.Look look = HolidayTheme.look(holidayGadget, snowGlobe);
        if (!look.snow) return;
        SnowfallView snow = findViewById(R.id.profile_snowfall);
        snow.setFlakeColor(ContextCompat.getColor(this, R.color.holiday_snow_on_surface));
        snow.setGlobe(look.globe);
        snow.setVisibility(View.VISIBLE);
    }

    private void shareCard() {
        // Only reachable on the self profile (share button is gated by isSelf), so local
        // weekly steps + the logged-in AFIT balance are correct — pass them for parity with
        // the dashboard share (enables the Today / This Week toggle here too).
        Intent intent = new Intent(this, ShareAchievementActivity.class);
        intent.putExtra("steps", String.valueOf(shareSteps));
        intent.putExtra("weekly_steps", String.valueOf(new StepsDBHelper(this).fetchWeeklyStepCount()));
        intent.putExtra("rank", shareRank);
        intent.putExtra("username", username);
        if (MainActivity.userFullBalance != null) {
            intent.putExtra("afit", String.format(Locale.getDefault(), "%.2f", MainActivity.userFullBalance));
        }
        startActivity(intent);
    }

    // ── Friend action button (other users only) ──────────────────────────────────

    private void setupFriendButton() {
        final Button friendBtn = findViewById(R.id.btn_friend_action);
        final String me = prefs.getString("actifitUser", "");
        if (me.isEmpty() || username.equalsIgnoreCase(me)) return;
        friendBtn.setVisibility(View.VISIBLE);
        friendBtn.setEnabled(false);
        friendBtn.setText(R.string.friends_action_loading);
        refreshFriendState(friendBtn, me);
    }

    // ── Profile badges (ISO, activity levels, lucky doubled-up, charity) ─────────

    /** The wave catalog (names and art of held badges) and, own profile, progress for the entry. */
    private void loadWaveBadges() {
        if (username == null || username.isEmpty()) return;
        BadgesApi.loadWave(this, queue, isSelf ? username : null, (cat, prog) -> {
            if (isFinishing() || isDestroyed()) return;
            if (cat != null) waveCatalog = cat;
            if (prog != null) waveProgress = prog;
            renderBadges(null);
            bindWaveEntry();
        });
        if (isSelf) {
            BadgesApi.loadClaimable(this, queue, username, c -> {
                if (isFinishing() || isDestroyed()) return;
                waveClaimable = c;
                bindWaveEntry();
            });
        }
    }

    private void bindWaveEntry() {
        TextView entry = findViewById(R.id.badges_wave_entry);
        if (!isSelf || waveCatalog == null) {
            entry.setVisibility(View.GONE);
            return;
        }
        // The bot's list of badges ready to claim (every level reached, as web and iOS count);
        // until it is live (bot 0.3.20) the progress count, one per family.
        int count = 0;
        if (waveClaimable != null) {
            for (String id : waveClaimable.ids) if (BadgeWave.isWaveBadge(waveCatalog, id)) count++;
        } else if (waveProgress != null) {
            count = waveProgress.claimableCount();
        }
        String text = "🏅  " + getString(R.string.badges_progress_entry);
        if (count > 0) text += "  ·  " + getResources().getQuantityString(R.plurals.badges_to_claim, count, count);
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        entry.setText(text + (rtl ? "  ‹" : "  ›"));
        entry.setOnClickListener(v -> {
            waveScreenOpened = true;
            startActivity(new android.content.Intent(this, BadgeProgressActivity.class));
        });
        entry.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waveScreenOpened) {
            // claims made there: recount the entry and show the new badges in the strip
            waveScreenOpened = false;
            loadWaveBadges();
            refreshBadges(null);
        }
    }

    /** Shows the cached badges at once, then refreshes them (and, own profile, eligibility). */
    private void loadBadges() {
        if (username == null || username.isEmpty()) return;
        java.util.Set<String> cached = BadgesApi.cachedClaimed(this, username);
        if (cached != null) {
            badgesHeld = cached;
            renderBadges(null);
        }
        refreshBadges(null);
    }

    /** Refetches; {@code then} (may be null) runs on the main thread once the result is shown. */
    private void refreshBadges(Runnable then) {
        BadgesApi.load(this, queue, username, isSelf, snap -> {
            if (isFinishing() || isDestroyed()) return;
            if (snap.claimed != null) badgesHeld = snap.claimed;
            if (isSelf) badgesEligibility = snap.eligibility;
            renderBadges(null);
            maybeScrollToBadges();
            if (then != null) then.run();
        });
    }

    /** Opened for the badges (EXTRA_SHOW_BADGES): scroll to them once they are drawn. */
    private void maybeScrollToBadges() {
        if (!scrollToBadges) return;
        scrollToBadges = false;   // one try: a later refresh must not scroll on its own
        View header = findViewById(R.id.badges_header);
        if (header.getVisibility() != View.VISIBLE) return;
        androidx.core.widget.NestedScrollView scroll = findViewById(R.id.profile_scroll);
        // after the layout pass that places the just-shown header (getTop() is 0 before it)
        header.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                header.getViewTreeObserver().removeOnPreDrawListener(this);
                scroll.smoothScrollTo(0, header.getTop());
                return true;
            }
        });
    }

    /** Draws the badge tiles; {@code celebrate} is a just-claimed badge to animate (or null). */
    private void renderBadges(String celebrate) {
        if (isFinishing() || isDestroyed()) return;
        TextView header = findViewById(R.id.badges_header);
        TextView progress = findViewById(R.id.badges_progress);
        android.widget.HorizontalScrollView scroll = findViewById(R.id.badges_scroll);
        LinearLayout container = findViewById(R.id.badges_container);

        java.util.Set<String> held = badgesHeld == null
                ? java.util.Collections.<String>emptySet() : badgesHeld;
        // Until the held list is known a claim could duplicate one: offer no buttons then.
        BadgeLogic.Eligibility elig = badgesHeld == null ? null : badgesEligibility;

        java.util.List<String> ids = new ArrayList<>();
        ids.add(BadgeLogic.ISO);
        for (int lvl : BadgeLogic.visibleActivityLevels(held, isSelf)) ids.add(BadgeLogic.activityId(lvl));
        ids.add(BadgeLogic.DOUBLED_UP);
        ids.add(BadgeLogic.CHARITY);
        if (!isSelf) ids.retainAll(held);   // other users: only what they hold
        // server-checked badges show once held (the progress screen offers the rest)
        java.util.List<String> waveHeld = BadgeWave.heldInOrder(waveCatalog, held);
        if (ids.isEmpty() && waveHeld.isEmpty()) {
            header.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
            scroll.setVisibility(View.GONE);
            return;
        }

        // Claimable first, then held, then the rest — each group in catalog order.
        java.util.List<String> ordered = new ArrayList<>();
        for (BadgeLogic.State group : new BadgeLogic.State[]{BadgeLogic.State.CLAIMABLE,
                BadgeLogic.State.CLAIMED, BadgeLogic.State.MISSED, BadgeLogic.State.LOCKED}) {
            for (String id : ids) {
                if (BadgeLogic.stateOf(id, held, elig, isSelf) == group) ordered.add(id);
            }
            if (group == BadgeLogic.State.CLAIMED) ordered.addAll(waveHeld);
        }

        int heldCount = 0;
        for (String id : held) if (BadgeLogic.isKnown(id)) heldCount++;
        heldCount += waveHeld.size();
        header.setText(getResources().getQuantityString(R.plurals.badges_header, heldCount, heldCount));
        header.setVisibility(View.VISIBLE);

        long posts = elig == null ? -1 : elig.rewardedPosts;
        if (isSelf && posts >= 0) {
            long missing = BadgeLogic.postsToNextLevel(posts);
            if (missing == 0) {
                progress.setText(R.string.badges_activity_max);
            } else {
                int nextLevel = BadgeLogic.levelFor(posts) + 1;
                progress.setText(getResources().getQuantityString(R.plurals.badges_activity_progress,
                        (int) missing, (int) missing, nextLevel));
            }
            progress.setVisibility(View.VISIBLE);
        } else {
            progress.setVisibility(View.GONE);
        }

        container.removeAllViews();
        View celebrateTile = null;
        for (String id : ordered) {
            // a claim still running from an earlier screen: wait for its reply here too
            if (isSelf && BadgesApi.isClaiming(id)) awaitClaim(id);
            BadgeLogic.State state = waveHeld.contains(id) ? BadgeLogic.State.CLAIMED
                    : BadgeLogic.stateOf(id, held, elig, isSelf);
            View tile = bindBadgeTile(container, id, state);
            container.addView(tile);
            if (id.equals(celebrate)) celebrateTile = tile;
        }
        scroll.setVisibility(View.VISIBLE);
        if (celebrateTile != null) celebrateBadge(scroll, celebrateTile);
    }

    private View bindBadgeTile(LinearLayout parent, String id, BadgeLogic.State state) {
        View tile = getLayoutInflater().inflate(R.layout.profile_badge_tile, parent, false);
        android.widget.ImageView art = tile.findViewById(R.id.badge_art);
        TextView name = tile.findViewById(R.id.badge_name);
        TextView status = tile.findViewById(R.id.badge_status);
        Button claim = tile.findViewById(R.id.badge_claim);
        View spinner = tile.findViewById(R.id.badge_claim_progress);

        name.setText(badgeName(id));
        Glide.with(this).load(isWave(id) ? BadgeWave.artUrl(waveCatalog.artOf(id)) : BadgeLogic.artUrl(id))
                .placeholder(R.drawable.badge_placeholder).error(R.drawable.badge_placeholder).into(art);
        if (state != BadgeLogic.State.CLAIMED) {
            android.graphics.ColorMatrix gray = new android.graphics.ColorMatrix();
            gray.setSaturation(0f);
            art.setColorFilter(new android.graphics.ColorMatrixColorFilter(gray));
            art.setAlpha(0.4f);
        }

        switch (state) {
            case CLAIMED:
                status.setText("✓ " + getString(R.string.badge_claimed));
                status.setTextColor(getColorCompat(R.color.md_theme_success));
                status.setVisibility(View.VISIBLE);
                break;
            case MISSED:
                status.setText(BadgeLogic.ISO.equals(id) ? R.string.badge_missed_event : R.string.badge_not_lucky_yet);
                status.setVisibility(View.VISIBLE);
                break;
            case CLAIMABLE:
                boolean thisOne = BadgesApi.isClaiming(id);
                claim.setVisibility(thisOne ? View.INVISIBLE : View.VISIBLE);
                claim.setEnabled(!BadgesApi.isAnyClaiming());
                spinner.setVisibility(thisOne ? View.VISIBLE : View.GONE);
                claim.setOnClickListener(v -> claimBadge(id));
                break;
            default:
                break;
        }
        int stateText;
        switch (state) {
            case CLAIMED: stateText = R.string.badge_state_claimed; break;
            case CLAIMABLE: stateText = R.string.badge_state_claimable; break;
            case MISSED: stateText = R.string.badge_state_missed; break;
            default: stateText = R.string.badge_state_locked; break;
        }
        tile.setContentDescription(getString(R.string.badge_tile_description, name.getText(), getString(stateText)));
        tile.setOnClickListener(v -> showBadgeInfo(id));
        return tile;
    }

    private boolean isWave(String id) {
        return BadgeWave.isWaveBadge(waveCatalog, id);
    }

    private String badgeName(String id) {
        if (isWave(id)) return waveCatalog.nameOf(id);
        if (BadgeLogic.ISO.equals(id)) return getString(R.string.badge_name_iso);
        if (BadgeLogic.DOUBLED_UP.equals(id)) return getString(R.string.badge_name_lucky);
        if (BadgeLogic.CHARITY.equals(id)) return getString(R.string.badge_name_charity);
        return getString(R.string.badge_name_activity, BadgeLogic.activityLevelOf(id));
    }

    private void showBadgeInfo(String id) {
        String message;
        if (isWave(id)) {
            String[] tiered = BadgeWave.parseTiered(id);
            String family = tiered != null ? tiered[0] : id;
            int res = BadgeWave.descRes(family);
            BadgeWave.Family f = waveCatalog.family(family);
            BadgeWave.Limited l = waveCatalog.limited(id);
            message = res != 0 ? getString(res) : f != null ? f.desc : l != null ? l.desc : "";
        } else if (BadgeLogic.ISO.equals(id)) message = getString(R.string.badge_desc_iso);
        else if (BadgeLogic.DOUBLED_UP.equals(id)) message = getString(R.string.badge_desc_lucky);
        else if (BadgeLogic.CHARITY.equals(id)) message = getString(R.string.badge_desc_charity);
        else {
            int lvl = BadgeLogic.activityLevelOf(id);
            int needed = (int) BadgeLogic.postsForLevel(lvl);
            message = getResources().getQuantityString(R.plurals.badge_desc_activity, needed, lvl, needed);
        }
        ActifitDialog.builder(this)
                .setTitle(badgeName(id))
                .setMessage(message)
                .setCloseButton(null)
                .show();
    }

    private void claimBadge(String id) {
        if (!isSelf || BadgesApi.isAnyClaiming()) return;
        awaitClaim(id);
        renderBadges(null);
    }

    /**
     * Starts the claim, or joins one already in flight (e.g. begun on a profile screen the
     * user has since closed), and handles its reply. Never re-renders by itself, so the
     * renderer may call it.
     */
    private void awaitClaim(String id) {
        if (!awaitedClaims.add(id)) return;
        BadgesApi.claim(this, username, id, reply -> {
            awaitedClaims.remove(id);
            if (isFinishing() || isDestroyed()) return;
            switch (reply) {
                case SUCCESS:
                    java.util.Set<String> held = new java.util.LinkedHashSet<>();
                    if (badgesHeld != null) held.addAll(badgesHeld);
                    held.add(id);
                    badgesHeld = held;
                    renderBadges(id);
                    android.widget.Toast.makeText(this, getString(R.string.badge_claim_success, badgeName(id)),
                            android.widget.Toast.LENGTH_SHORT).show();
                    break;
                case NOT_ELIGIBLE:
                    android.widget.Toast.makeText(this, R.string.badge_claim_not_met,
                            android.widget.Toast.LENGTH_LONG).show();
                    refreshBadges(null);
                    break;
                case AUTH:
                    android.widget.Toast.makeText(this, R.string.badge_claim_login_again,
                            android.widget.Toast.LENGTH_LONG).show();
                    renderBadges(null);
                    break;
                default:
                    // The claim may have been stored before the reply was lost: refetch the
                    // list first, and only offer a retry while the badge is still unclaimed.
                    renderBadges(null);
                    refreshBadges(() -> {
                        if (badgesHeld != null && badgesHeld.contains(id)) {
                            BadgeHomeNudge.invalidate();
                            return;
                        }
                        com.google.android.material.snackbar.Snackbar
                                .make(findViewById(android.R.id.content), R.string.badge_claim_network,
                                        com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                                .setAction(R.string.retry_action, v -> {
                                    if (BadgeLogic.stateOf(id, badgesHeld, badgesEligibility, true)
                                            == BadgeLogic.State.CLAIMABLE) claimBadge(id);
                                })
                                .show();
                    });
                    break;
            }
        });
    }

    /** A short pulse on the claimed badge, scrolled into view. */
    private void celebrateBadge(android.widget.HorizontalScrollView scroll, View tile) {
        scroll.post(() -> scroll.smoothScrollTo(Math.max(0, tile.getLeft() - dp(16)), 0));
        View art = tile.findViewById(R.id.badge_art);
        art.setScaleX(0.6f);
        art.setScaleY(0.6f);
        art.animate().scaleX(1.35f).scaleY(1.35f).setDuration(220)
                .withEndAction(() -> art.animate().scaleX(1f).scaleY(1f).setDuration(280).start())
                .start();
    }

    /** Badges this user earned in Arena challenges; the section stays hidden when there are none. */
    private void loadArenaBadges() {
        if (username == null || username.isEmpty()) return;
        ArenaApi.getBadges(this, queue, username, (badges, total) -> {
            if (badges.isEmpty() || isFinishing() || isDestroyed()) return;
            TextView header = findViewById(R.id.arena_badges_header);
            android.widget.LinearLayout container = findViewById(R.id.arena_badges_container);
            container.removeAllViews();
            for (ArenaChallenge.Badge b : badges) {
                TextView row = new TextView(this);
                // Fall back to the badge name so a missing title never leaves a dangling dash.
                String title = b.challengeTitle.isEmpty() ? b.name : b.challengeTitle;
                row.setText("\uD83C\uDFC5  " + getString(b.official ? R.string.arena_badge_row
                        : R.string.arena_badge_row_community, b.name, title));
                row.setTextColor(getResources().getColor(R.color.md_theme_onSurface));
                row.setPadding(0, 0, 0, getResources().getDimensionPixelSize(R.dimen.spacing_sm));
                container.addView(row);
            }
            header.setText(getResources().getQuantityString(R.plurals.arena_badges_header, total, total));
            header.setVisibility(View.VISIBLE);
            container.setVisibility(View.VISIBLE);
        });
    }

    /** Show the friends this profile shares with the logged-in viewer (count + tappable avatars). */
    private void loadMutualFriends() {
        final String me = prefs.getString("actifitUser", "");
        if (me.isEmpty() || username.equalsIgnoreCase(me)) return;
        final java.util.HashSet<String> mine = new java.util.HashSet<>();
        final org.json.JSONArray[] theirs = {null};
        final boolean[] done = {false, false};
        queue.add(new com.android.volley.toolbox.JsonArrayRequest(com.android.volley.Request.Method.GET,
                Utils.apiUrl(this) + "userFriends/" + me, null,
                arr -> {
                    for (int i = 0; i < arr.length(); i++) {
                        try {
                            String f = arr.getJSONObject(i).optString("friend");
                            if (f != null && !f.isEmpty()) mine.add(f);
                        } catch (Exception ignored) {}
                    }
                    done[0] = true; combineMutual(done, mine, theirs);
                },
                err -> { done[0] = true; combineMutual(done, mine, theirs); }));
        queue.add(new com.android.volley.toolbox.JsonArrayRequest(com.android.volley.Request.Method.GET,
                Utils.apiUrl(this) + "userFriends/" + username, null,
                arr -> { theirs[0] = arr; done[1] = true; combineMutual(done, mine, theirs); },
                err -> { theirs[0] = new org.json.JSONArray(); done[1] = true; combineMutual(done, mine, theirs); }));
    }

    private void combineMutual(boolean[] done, java.util.HashSet<String> mine, org.json.JSONArray[] theirs) {
        if (!(done[0] && done[1])) return;
        java.util.ArrayList<String> mutual = new java.util.ArrayList<>();
        if (theirs[0] != null) {
            for (int i = 0; i < theirs[0].length(); i++) {
                try {
                    String f = theirs[0].getJSONObject(i).optString("friend");
                    if (f != null && !f.isEmpty() && mine.contains(f) && !mutual.contains(f)) mutual.add(f);
                } catch (Exception ignored) {}
            }
        }
        renderMutualFriends(mutual);
    }

    private void renderMutualFriends(java.util.List<String> mutual) {
        if (mutual.isEmpty() || isFinishing() || isDestroyed()) return;
        TextView header = findViewById(R.id.mutual_friends_header);
        android.widget.HorizontalScrollView scroll = findViewById(R.id.mutual_friends_scroll);
        android.widget.LinearLayout container = findViewById(R.id.mutual_friends_container);
        container.removeAllViews();
        String imgTpl = getString(R.string.hive_image_host_url);
        for (final String u : mutual) {
            View chip = getLayoutInflater().inflate(R.layout.profile_mutual_chip, container, false);
            android.widget.ImageView av = chip.findViewById(R.id.mutual_avatar);
            TextView h = chip.findViewById(R.id.mutual_handle);
            h.setText("@" + u);
            com.bumptech.glide.Glide.with(this)
                    .load(imgTpl.replace("USERNAME", u))
                    .placeholder(R.drawable.default_pic)
                    .error(R.drawable.default_pic)
                    .into(av);
            chip.setOnClickListener(v -> {
                Intent i = new Intent(this, ProfileActivity.class);
                i.putExtra(EXTRA_USERNAME, u);
                startActivity(i);
            });
            container.addView(chip);
        }
        header.setText(getResources().getQuantityString(R.plurals.friends_stat_mutual, mutual.size(), mutual.size()));
        header.setVisibility(View.VISIBLE);
        scroll.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        if (queue != null) queue.cancelAll(req -> true);   // don't deliver onto a dead activity
        super.onDestroy();
    }

    private void refreshFriendState(final Button friendBtn, final String me) {
        friendBtn.setEnabled(false);
        final boolean[] done = {false, false};
        final boolean[] flags = {false, false, false}; // isFriend, sent, received
        final Runnable apply = () -> {
            if (done[0] && done[1]) applyFriendState(friendBtn, me, flags[0], flags[1], flags[2]);
        };
        queue.add(new com.android.volley.toolbox.JsonArrayRequest(com.android.volley.Request.Method.GET,
                Utils.apiUrl(this) + "userFriends/" + me, null,
                arr -> {
                    for (int i = 0; i < arr.length(); i++) {
                        try {
                            if (username.equalsIgnoreCase(arr.getJSONObject(i).optString("friend"))) { flags[0] = true; break; }
                        } catch (Exception ignored) {}
                    }
                    done[0] = true; apply.run();
                }, err -> { done[0] = true; apply.run(); }));
        queue.add(new com.android.volley.toolbox.JsonObjectRequest(com.android.volley.Request.Method.GET,
                Utils.apiUrl(this) + "userFriendRequests/" + me, null,
                obj -> {
                    org.json.JSONArray sent = obj.optJSONArray("sent_pending");
                    if (sent != null) for (int i = 0; i < sent.length(); i++) {
                        try { if (username.equalsIgnoreCase(sent.getJSONObject(i).optString("target"))) { flags[1] = true; break; } } catch (Exception ignored) {}
                    }
                    org.json.JSONArray rec = obj.optJSONArray("received_pending");
                    if (rec != null) for (int i = 0; i < rec.length(); i++) {
                        try { if (username.equalsIgnoreCase(rec.getJSONObject(i).optString("initiator"))) { flags[2] = true; break; } } catch (Exception ignored) {}
                    }
                    done[1] = true; apply.run();
                }, err -> { done[1] = true; apply.run(); }));
    }

    private void applyFriendState(final Button friendBtn, final String me,
                                  boolean isFriend, boolean sent, boolean received) {
        friendBtn.setEnabled(true);
        final FriendsApi.Callback cb = (success, message) -> {
            android.widget.Toast.makeText(this,
                    getString(success ? R.string.friends_action_done : R.string.friends_action_failed),
                    android.widget.Toast.LENGTH_SHORT).show();
            refreshFriendState(friendBtn, me);
        };
        // Mirror the list rows' per-state colour: green to accept, muted grey for
        // pending/already-friends, primary red only for the "Add Friend" call to action.
        if (isFriend) {
            friendBtn.setText(R.string.profile_friend_friends);
            tintFriendButton(friendBtn, R.color.md_theme_textSecondary);
            friendBtn.setOnClickListener(v -> ActifitDialog.builder(this)
                    .setTitle(R.string.dialog_title_confirm)
                    .setMessage(getString(R.string.friends_confirm_unfriend, username))
                    .setPositiveButton(R.string.friends_action_unfriend, (d, w) -> { friendBtn.setEnabled(false); FriendsApi.unfriend(this, this, me, username, cb); })
                    .setNegativeButton(R.string.close_button, null).show());
        } else if (received) {
            friendBtn.setText(R.string.profile_friend_accept);
            tintFriendButton(friendBtn, R.color.actifitDarkGreen);
            friendBtn.setOnClickListener(v -> { friendBtn.setEnabled(false); FriendsApi.acceptFriend(this, this, me, username, cb); });
        } else if (sent) {
            friendBtn.setText(R.string.profile_friend_pending);
            tintFriendButton(friendBtn, R.color.md_theme_textSecondary);
            friendBtn.setOnClickListener(v -> { friendBtn.setEnabled(false); FriendsApi.cancelRequest(this, this, me, username, cb); });
        } else {
            friendBtn.setText(R.string.profile_friend_add);
            tintFriendButton(friendBtn, R.color.md_theme_primary);
            friendBtn.setOnClickListener(v -> { friendBtn.setEnabled(false); FriendsApi.addFriend(this, this, me, username, cb); });
        }
    }

    private void tintFriendButton(Button friendBtn, int colorRes) {
        friendBtn.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(getResources().getColor(colorRes)));
    }

    private void openUrl(String url) {
        try {
            CustomTabsIntent customTabsIntent = new CustomTabsIntent.Builder().build();
            customTabsIntent.launchUrl(this, Uri.parse(url));
        } catch (Exception e) {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        }
    }

    private int firstIntFromMeta(JSONObject meta, String key) {
        String s = firstStringFromMeta(meta, key);
        if (s == null) return -1;
        try {
            return (int) Float.parseFloat(s);
        } catch (Exception e) {
            return -1;
        }
    }

    private String firstStringFromMeta(JSONObject meta, String key) {
        if (meta == null) return null;
        try {
            Object val = meta.opt(key);
            if (val instanceof JSONArray) {
                JSONArray arr = (JSONArray) val;
                return arr.length() > 0 ? arr.optString(0) : null;
            }
            if (val != null) {
                return val.toString();
            }
        } catch (Exception e) {
            // ignore
        }
        return null;
    }

    private String formatDate(String yyyymmdd) {
        if (yyyymmdd == null || yyyymmdd.length() != 8) return yyyymmdd == null ? "" : yyyymmdd;
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyyMMdd", Locale.ENGLISH);
            SimpleDateFormat out = new SimpleDateFormat("MMM d, yyyy", Locale.getDefault());
            return out.format(in.parse(yyyymmdd));
        } catch (Exception e) {
            return yyyymmdd;
        }
    }

    private int getColorCompat(int resId) {
        return androidx.core.content.ContextCompat.getColor(this, resId);
    }

    private int outValueSelectableBackground() {
        android.util.TypedValue outValue = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        return outValue.resourceId;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
