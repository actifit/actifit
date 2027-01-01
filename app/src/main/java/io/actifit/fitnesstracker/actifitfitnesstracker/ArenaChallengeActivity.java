package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.volley.RequestQueue;
import com.bumptech.glide.Glide;

import org.json.JSONObject;

import java.text.NumberFormat;
import java.util.List;

/**
 * One Arena challenge: hero, facts, how it works, prizes, standings and Join / Leave.
 * Launch with the string extra {@link #EXTRA_CHALLENGE_ID}.
 *
 * Join/leave is broadcast on-chain and indexed by the backend a few seconds later, so the
 * new state is shown optimistically from {@link ArenaPendingStore} until the server agrees.
 */
public class ArenaChallengeActivity extends BaseActivity {

    public static final String EXTRA_CHALLENGE_ID = "challenge_id";
    /** Set by the Arena list. Without it (dashboard card, notification) Back opens the Arena. */
    public static final String EXTRA_FROM_ARENA = "from_arena";

    // The board is capped on screen; the viewer's own row is appended if it falls below.
    private static final int MAX_STANDING_ROWS = 50;

    private String challengeId;
    private String me;
    private RequestQueue arenaQueue;
    private ArenaChallenge challenge;
    private List<ArenaChallenge.StandingRow> standings;
    private long standingsAtMs = -1;
    private boolean acting = false;
    private int statusRes = 0;
    // Bumped per load(); an older response arriving late must not overwrite a newer one.
    private int loadGeneration = 0;

    private View scroll, progress, actionBar;
    private TextView message, actionStatus;
    private Button actionButton;

    // ---- Routine challenges (#189) ----
    // Live check-in status for the viewer; null until loaded (the stored score is the fallback).
    private ArenaChallenge.CheckinStatus checkin;
    private boolean recording = false;      // check-in broadcast, waiting for the index
    private boolean checkinFailed = false;  // broadcast rejected or not confirmed in time
    // Bumped to cancel an in-flight confirmation poll (new check-in, destroy).
    private int pollRun = 0;
    // When the current check-in was started (before signing); 0 = none in flight. Saved
    // across recreation so a rotation mid check-in resumes confirming.
    private long recordingStartedAt = 0;
    private int statusSeq = 0;               // newest status request; older answers are dropped
    private boolean pendingCheckin = false;  // player asked to check in before the challenge loaded
    private static final String STATE_RECORDING_AT = "arena_recording_at";
    private static final String STATE_FAILED = "arena_checkin_failed";
    private static final String STATE_PENDING_CHECKIN = "arena_pending_checkin";
    private String renderedDay = null;      // UTC day the routine UI was last drawn for
    private boolean renderedCutoff = false; // whether the action bar was drawn in the last minute before 00:00 UTC
    private final android.os.Handler poller = new android.os.Handler(android.os.Looper.getMainLooper());
    private androidx.activity.result.ActivityResultLauncher<Intent> playerLauncher;
    // Routine content (#203): what the routine section shows; null while a served routine
    // has never loaded. routineFor names the challenge + routine it belongs to.
    private ArenaRoutine routine;
    private boolean routineFailed = false;
    private String routineFor = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_arena_challenge);

        scroll = findViewById(R.id.arena_detail_scroll);
        progress = findViewById(R.id.arena_detail_progress);
        message = findViewById(R.id.arena_detail_message);
        actionBar = findViewById(R.id.arena_action_bar);
        actionStatus = findViewById(R.id.arena_action_status);
        actionButton = findViewById(R.id.arena_action_button);
        View back = findViewById(R.id.arena_back_button);
        back.setOnClickListener(v -> goBack());
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) back.setScaleX(-1f);
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                goBack();
            }
        });
        message.setOnClickListener(v -> load());
        actionButton.setOnClickListener(v -> onActionClicked());
        playerLauncher = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), result -> {
                    Intent data = result.getData();
                    if (result.getResultCode() == RESULT_OK && data != null
                            && data.getBooleanExtra(ArenaRoutinePlayerActivity.EXTRA_CHECKIN, false)) {
                        checkIn();
                    }
                });
        findViewById(R.id.arena_routine_start).setOnClickListener(v -> openPlayer(0));
        findViewById(R.id.arena_progress_leave).setOnClickListener(v -> onLeaveRoutine());

        if (savedInstanceState != null) {
            // Rotation / process recreation mid-check-in: resume confirming instead of
            // offering the button again (which would sign a second, wasted check-in).
            recordingStartedAt = savedInstanceState.getLong(STATE_RECORDING_AT, 0);
            checkinFailed = savedInstanceState.getBoolean(STATE_FAILED, false);
            pendingCheckin = savedInstanceState.getBoolean(STATE_PENDING_CHECKIN, false);
            recording = !checkinFailed && recordingStartedAt > 0
                    && System.currentTimeMillis() - recordingStartedAt < ArenaLogic.CHECKIN_POLL_LIMIT_MS;
        }
        challengeId = getIntent().getStringExtra(EXTRA_CHALLENGE_ID);
        arenaQueue = ActifitQueue.scoped(this);
        if (challengeId == null || challengeId.isEmpty()) {
            showMessage(R.string.arena_not_found, false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Re-read the user each time: they may have just come back from logging in.
        me = getSharedPreferences("actifitSets", MODE_PRIVATE).getString("actifitUser", "");
        if (challengeId != null && !challengeId.isEmpty()) load();
        clock.removeCallbacks(tickClock);
        clock.post(tickClock);
    }

    @Override
    protected void onPause() {
        clock.removeCallbacks(tickClock);
        super.onPause();
    }

    /**
     * Opened from somewhere other than the Arena list (dashboard card, notification), Back
     * still leads to the Arena rather than straight out to the dashboard.
     */
    private void goBack() {
        if (!getIntent().getBooleanExtra(EXTRA_FROM_ARENA, false)) {
            Intent i = new Intent(this, ArenaActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
            finish();
            // It is a step back for the user, so animate it like one.
            overridePendingTransition(android.R.anim.slide_in_left, android.R.anim.slide_out_right);
            return;
        }
        finish();
    }

    // The "Starts in …" / "Ends in …" chip counts down live until the challenge closes.
    private final android.os.Handler clock = new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView timeChip;
    private boolean endedRendered = false;
    private boolean upcomingRendered = false;
    private final Runnable tickClock = new Runnable() {
        @Override
        public void run() {
            if (challenge != null) {
                if (timeChip == null) timeChip = findViewById(R.id.arena_chip_time);
                TextView chip = timeChip;
                if (upcomingRendered && !ArenaLogic.isUpcoming(challenge.state, challenge.startMs, System.currentTimeMillis())) {
                    // The moment it starts: check-ins open, the routine becomes today's and
                    // the report note shows today's steps.
                    render();
                } else if (challenge.isRoutine() && renderedDay != null   // a new UTC day (#189)
                        && !renderedDay.equals(ArenaLogic.utcDay(System.currentTimeMillis()))) {
                    renderRoutine();
                    renderAction();
                } else if (challenge.isRoutine()
                        && renderedCutoff != ArenaLogic.inCheckinCutoff(System.currentTimeMillis())) {
                    renderedCutoff = !renderedCutoff;
                    renderAction();   // check-in closes for the last minute of the UTC day
                }
                // The moment the window closes, drop the Join/Leave button too.
                if (!endedRendered && ArenaLogic.hasEnded(challenge.endMs, System.currentTimeMillis())) {
                    endedRendered = true;
                    renderAction();
                }
                chip.setText(chipTimeText(challenge));
            }
            clock.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        // Also while still signing (acting): the broadcast may land after we are gone.
        out.putLong(STATE_RECORDING_AT, (recording || acting || checkinFailed) ? recordingStartedAt : 0);
        out.putBoolean(STATE_FAILED, checkinFailed);
        out.putBoolean(STATE_PENDING_CHECKIN, pendingCheckin);
    }

    @Override
    protected void onDestroy() {
        stopMoveLoops(findViewById(R.id.arena_routine_moves));
        clock.removeCallbacks(tickClock);
        actionButton.removeCallbacks(reload);
        stopPolling();
        if (arenaQueue != null) {
            // A join/leave still in flight is NOT cancelled server-side; its optimistic
            // state was stored before sending, so the next visit still reflects it.
            arenaQueue.cancelAll(req -> true);
            arenaQueue.stop();
        }
        super.onDestroy();
    }

    /** Stop the animated move loops in the routine list (before rebuilding it / on destroy). */
    private static void stopMoveLoops(android.view.ViewGroup moves) {
        if (moves == null) return;
        for (int i = 0; i < moves.getChildCount(); i++) {
            View art = moves.getChildAt(i).findViewById(R.id.arena_move_art);
            if (art instanceof ImageView) ArenaMoveArt.stop((ImageView) art);
        }
    }

    private void load() {
        if (challenge == null) {
            progress.setVisibility(View.VISIBLE);
            message.setVisibility(View.GONE);
        }
        final int gen = ++loadGeneration;
        ArenaApi.getChallenge(this, arenaQueue, challengeId, me, (detail, notFound) -> {
            if (gen != loadGeneration) return;
            progress.setVisibility(View.GONE);
            if (detail == null) {
                // Keep showing what we have if only a refresh failed.
                if (challenge == null) {
                    showMessage(notFound ? R.string.arena_not_found : R.string.arena_load_error, !notFound);
                }
                return;
            }
            challenge = detail;
            // The "couldn't confirm" note belongs to one load; a failed-action note stays
            // until the next tap.
            if (statusRes == R.string.arena_pending_expired) statusRes = 0;
            noteExpiredPending();
            render();
            if (challenge.isRoutine()) {
                loadCheckinStatus();
                loadRoutine();
                resumeAfterRecreate();
            }
        });
        ArenaApi.getStandings(this, arenaQueue, challengeId, (rows, computedAtMs) -> {
            if (gen != loadGeneration) return;
            if (rows == null) {
                // Failed refresh: keep the board we have rather than claim there is none.
                if (standings != null) return;
                rows = new java.util.ArrayList<>();
            }
            standings = rows;
            standingsAtMs = computedAtMs;
            if (challenge != null) renderStandings();
        });
    }

    /** A join/leave the backend never applied: say so once, before the store forgets it. */
    private void noteExpiredPending() {
        if (me == null || me.isEmpty()) return;
        ArenaPendingStore.Pending p = ArenaPendingStore.get(this, me, challenge.id);
        if (ArenaLogic.pendingExpired(challenge.serverJoined, p.op, p.atMs, System.currentTimeMillis())) {
            statusRes = R.string.arena_pending_expired;
        }
    }

    private void showMessage(int textRes, boolean retryable) {
        progress.setVisibility(View.GONE);
        scroll.setVisibility(View.GONE);
        actionBar.setVisibility(View.GONE);
        message.setText(textRes);
        message.setClickable(retryable);
        message.setVisibility(View.VISIBLE);
    }

    private void render() {
        ArenaChallenge c = challenge;
        message.setVisibility(View.GONE);
        scroll.setVisibility(View.VISIBLE);

        ImageView art = findViewById(R.id.arena_hero_art);
        Glide.with(this).load(ArenaLogic.artUrl(c.art, c.type)).centerCrop().into(art);

        setText(R.id.arena_chip_recurrence, ArenaCardAdapter.recurrenceText(this, c));
        upcomingRendered = ArenaLogic.isUpcoming(c.state, c.startMs, System.currentTimeMillis());
        setText(R.id.arena_chip_time, chipTimeText(c));
        setText(R.id.arena_detail_title, c.title);
        setText(R.id.arena_detail_tagline, ArenaCardAdapter.taglineText(this, c));
        setText(R.id.arena_detail_participants, getResources().getQuantityString(
                R.plurals.arena_participants, Math.max(0, c.participantCount), Math.max(0, c.participantCount)));

        setText(R.id.arena_fact_length, durationText(c));
        setText(R.id.arena_fact_scored_by, scoredByText(c));
        setText(R.id.arena_fact_starts, ArenaCardAdapter.dateText(this, c.startMs));
        setText(R.id.arena_fact_ends, ArenaCardAdapter.dateText(this, c.endMs));

        setText(R.id.arena_detail_how, ArenaCardAdapter.howItWorksText(this, c));
        setText(R.id.arena_detail_prizes, c.isRoutine() ? routinePrizeText(c) : ArenaCardAdapter.prizeText(this, c));
        TextView badges = findViewById(R.id.arena_detail_badges);
        if (c.offeredBadges.isEmpty() || c.isRoutine()) {
            badges.setVisibility(View.GONE);
        } else {
            badges.setText(getString(R.string.arena_badge_award) + " " + TextUtils.join(", ", c.offeredBadges));
            badges.setVisibility(View.VISIBLE);
        }
        // The reminder only helps while there is still something to score.
        TextView note = findViewById(R.id.arena_report_note);
        // Step reports don't score a routine challenge, so the step reminder is hidden there.
        note.setVisibility(ArenaLogic.isJoinable(c.state) && !c.isRoutine() ? View.VISIBLE : View.GONE);
        findViewById(R.id.arena_fair_play).setVisibility(c.isRoutine() ? View.GONE : View.VISIBLE);
        // Before the start today's steps won't count, so only the general reminder.
        note.setText(ArenaCardAdapter.isJoined(this, me, c) && !upcomingRendered
                ? todayText(c) : getString(R.string.arena_report_note));

        renderOwnResult();
        renderRoutine();
        renderAction();
        renderStandings();
    }

    private void renderOwnResult() {
        TextView out = findViewById(R.id.arena_your_result);
        ArenaChallenge.Participant mine = challenge.participant(me);
        if (mine == null || mine.resultRank <= 0) {
            out.setVisibility(View.GONE);
            return;
        }
        out.setText(mine.rewardAfit > 0
                ? getString(R.string.arena_your_result_afit, mine.resultRank, formatNumber(mine.rewardAfit))
                : getString(R.string.arena_your_result, mine.resultRank));
        out.setVisibility(View.VISIBLE);
    }

    private void renderAction() {
        ArenaChallenge c = challenge;
        renderInvite(c);
        if (renderRoutineAction(c)) return;
        boolean loggedIn = me != null && !me.isEmpty();
        ArenaLogic.Membership m = ArenaPendingStore.resolve(this, me, c.id, c.serverJoined);
        boolean joined = m == ArenaLogic.Membership.JOINED || m == ArenaLogic.Membership.PENDING_JOIN;
        boolean joinable = ArenaLogic.isJoinable(c.state)
                && !ArenaLogic.hasEnded(c.endMs, System.currentTimeMillis());

        int status = statusRes;
        if (status == 0) {
            if (m == ArenaLogic.Membership.PENDING_JOIN) status = R.string.arena_join_pending;
            else if (m == ArenaLogic.Membership.PENDING_LEAVE) status = R.string.arena_leave_pending;
            else if (joined) status = R.string.arena_joined;
            else if (!joinable) status = R.string.arena_closed;
        }
        if (status == 0) {
            actionStatus.setVisibility(View.GONE);
        } else {
            actionStatus.setText(status);
            actionStatus.setVisibility(View.VISIBLE);
        }

        if (!joinable) {
            // Closed: nothing to do, but a participant still sees that they were in.
            actionButton.setVisibility(View.GONE);
        } else {
            actionButton.setVisibility(View.VISIBLE);
            actionButton.setEnabled(!acting);
            actionButton.setAlpha(1f);
            if (acting) actionButton.setText(R.string.arena_working);
            else if (!loggedIn) actionButton.setText(R.string.arena_login_to_join);
            else actionButton.setText(joined ? R.string.arena_leave : R.string.arena_join);
        }
        actionBar.setVisibility(actionButton.getVisibility() == View.VISIBLE || status != 0
                ? View.VISIBLE : View.GONE);
    }

    /**
     * "Invite friends": only for an athlete in the challenge while it can still be joined, the
     * same rule as the website. The link carries their account as the referrer.
     */
    private void renderInvite(ArenaChallenge c) {
        boolean show = false;
        if (c != null && me != null && !me.isEmpty()) {
            ArenaLogic.Membership m = ArenaPendingStore.resolve(this, me, c.id, c.serverJoined);
            boolean joined = m == ArenaLogic.Membership.JOINED || m == ArenaLogic.Membership.PENDING_JOIN;
            boolean joinable = ArenaLogic.isJoinable(c.state)
                    && !ArenaLogic.hasEnded(c.endMs, System.currentTimeMillis());
            show = joined && joinable && !ArenaInvite.url(inviteId(c), me).isEmpty();
        }
        View button = findViewById(R.id.arena_invite_button);
        button.setVisibility(show ? View.VISIBLE : View.GONE);
        findViewById(R.id.arena_invite_hint).setVisibility(show ? View.VISIBLE : View.GONE);
        // the account the button was drawn for, not whoever is logged in when it's tapped
        final String sharer = me;
        if (show) button.setOnClickListener(v -> shareInvite(challenge, sharer));
    }

    private static String inviteId(ArenaChallenge c) {
        return ArenaInvite.inviteId(c.parentId, c.recurrence, c.id);
    }

    private void shareInvite(ArenaChallenge c, String sharer) {
        if (c == null) return;
        String link = ArenaInvite.url(inviteId(c), sharer);
        if (link.isEmpty()) return;
        String title = c.title == null || c.title.trim().isEmpty() ? c.id : c.title.trim();
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, getString(R.string.arena_invite_text, title) + "\n" + link);
        try {
            startActivity(Intent.createChooser(send, getString(R.string.arena_invite_button)));
        } catch (android.content.ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, link, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** Skip comes back here (onResume re-reads the user); a new login opens the dashboard. */
    private void openLogin() {
        // SINGLE_TOP: a second quick tap finds login already on top and doesn't open another
        startActivity(new Intent(this, LoginActivity.class).putExtra(LoginActivity.EXTRA_RETURN, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private void onActionClicked() {
        if (challenge == null || acting) return;
        if (me == null || me.isEmpty()) {
            openLogin();
            return;
        }
        if (challenge.isRoutine() && ArenaCardAdapter.isJoined(this, me, challenge)) {
            checkIn();
            return;
        }
        joinOrLeave();
    }

    /** Join when out, leave when in (or joining). */
    private void joinOrLeave() {
        if (challenge == null || acting || me == null || me.isEmpty()) return;
        ArenaLogic.Membership m = ArenaPendingStore.resolve(this, me, challenge.id, challenge.serverJoined);
        final boolean leaving = m == ArenaLogic.Membership.JOINED || m == ArenaLogic.Membership.PENDING_JOIN;
        final String id = challenge.id;
        acting = true;
        statusRes = 0;
        // Stored BEFORE sending: if the user leaves mid-request the op may still land, and
        // the next visit must not offer the same action again.
        ArenaPendingStore.put(this, me, id, leaving ? ArenaLogic.OP_LEAVE : ArenaLogic.OP_JOIN);
        ArenaHomeCard.invalidate();   // membership is changing; the dashboard card must refetch
        renderAction();
        ArenaApi.ActionCallback done = success -> {
            acting = false;
            if (!success) {
                ArenaPendingStore.clear(this, me, id);
                statusRes = R.string.arena_action_failed;
            }
            // The backend indexes the op within a few blocks; look again so the screen
            // settles on its own. Also after a failure — a timed-out request may have landed.
            actionButton.postDelayed(reload, 10000);
            actionButton.postDelayed(reload, 30000);
            renderAction();
        };
        if (leaving) ArenaApi.leave(this, arenaQueue, me, id, done);
        else ArenaApi.join(this, arenaQueue, me, id, done);
    }

    private final Runnable reload = () -> {
        if (!isFinishing() && !isDestroyed() && !acting) load();
    };

    private void renderStandings() {
        LinearLayout container = findViewById(R.id.arena_standings_container);
        TextView empty = findViewById(R.id.arena_standings_empty);
        TextView updated = findViewById(R.id.arena_standings_updated);
        container.removeAllViews();
        if (challenge.isRoutine()) {
            // Ranked from participant scores (days completed), not the step board.
            findViewById(R.id.arena_my_standing).setVisibility(View.GONE);
            renderRoutineStandings(container, empty, updated);
            return;
        }
        if (standings == null) return;   // still loading
        renderMyStanding();

        if (standings.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            updated.setVisibility(View.GONE);
            return;
        }
        empty.setVisibility(View.GONE);
        if (standingsAtMs > 0) {
            updated.setText(getString(R.string.arena_standings_updated, DateUtils.getRelativeTimeSpanString(
                    standingsAtMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)));
            updated.setVisibility(View.VISIBLE);
        } else {
            updated.setVisibility(View.GONE);
        }

        String avatarTpl = getString(R.string.hive_image_host_url);
        boolean mineShown = false;
        for (int i = 0; i < standings.size(); i++) {
            ArenaChallenge.StandingRow r = standings.get(i);
            boolean isMe = r.entity.equals(me);
            if (i >= MAX_STANDING_ROWS && !(isMe && !mineShown)) continue;
            if (isMe) mineShown = true;
            container.addView(buildRow(container, r, isMe, avatarTpl));
        }
    }

    /** "You are #3 · 12,400 / 2,100 behind #2" for a participant while the challenge runs. */
    private void renderMyStanding() {
        TextView out = findViewById(R.id.arena_my_standing);
        if (!ArenaLogic.isJoinable(challenge.state) || !ArenaCardAdapter.isJoined(this, me, challenge)) {
            out.setVisibility(View.GONE);
            return;
        }
        String text = getString(R.string.arena_my_unranked);
        for (int i = 0; i < standings.size(); i++) {
            ArenaChallenge.StandingRow r = standings.get(i);
            if (!r.entity.equals(me)) continue;
            text = getString(R.string.arena_my_rank, r.rank, formatNumber(r.score)) + "\n";
            // The row above may be tied with me; the gap is to the nearest better rank.
            ArenaChallenge.StandingRow ahead = null;
            for (int j = i - 1; j >= 0 && ahead == null; j--) {
                if (standings.get(j).rank < r.rank) ahead = standings.get(j);
            }
            text += ahead == null ? getString(R.string.arena_my_leading)
                    : getString(R.string.arena_my_gap, formatNumber(Math.max(0, ahead.score - r.score)), ahead.rank);
            break;
        }
        out.setText(text);
        out.setVisibility(View.VISIBLE);
    }

    /** Today's steps on this phone, so a participant sees what is waiting on a report. */
    private String todayText(ArenaChallenge c) {
        // Steps say nothing about a distance-scored challenge.
        if ("distance".equals(c.metric)) return getString(R.string.arena_report_note);
        int steps;
        try {
            // -1 when nothing has been recorded today
            steps = Math.max(0, new StepsDBHelper(this).fetchTodayStepCount());
        } catch (Exception e) {
            return getString(R.string.arena_report_note);
        }
        return "goal_hit".equals(c.metric) && c.threshold > 0
                ? getString(R.string.arena_today_goal, formatNumber(steps), formatNumber(c.threshold))
                : getString(R.string.arena_today_steps, formatNumber(steps));
    }

    private View buildRow(LinearLayout parent, ArenaChallenge.StandingRow r, boolean isMe, String avatarTpl) {
        View row = getLayoutInflater().inflate(R.layout.arena_standing_row, parent, false);
        TextView rank = row.findViewById(R.id.arena_row_rank);
        TextView name = row.findViewById(R.id.arena_row_name);
        TextView score = row.findViewById(R.id.arena_row_score);
        TextView reward = row.findViewById(R.id.arena_row_reward);

        rank.setText(getString(R.string.arena_rank_format, r.rank));
        name.setText("@" + r.entity);
        score.setText(formatNumber(r.score));
        if (r.rank <= 3) rank.setTextColor(getResources().getColor(R.color.md_theme_primary));
        if (isMe) {
            name.setTypeface(name.getTypeface(), Typeface.BOLD);
            row.setBackgroundResource(R.drawable.profile_stat_tile);
        }

        // What this finisher earned, once the challenge is settled.
        ArenaChallenge.Participant p = challenge.participant(r.entity);
        if (p != null && (p.rewardAfit > 0 || !p.earnedBadges.isEmpty())) {
            StringBuilder sb = new StringBuilder();
            if (p.rewardAfit > 0) sb.append(getString(R.string.arena_reward_afit, formatNumber(p.rewardAfit)));
            if (!p.earnedBadges.isEmpty()) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(TextUtils.join(", ", p.earnedBadges));
            }
            reward.setText(sb);
            reward.setVisibility(View.VISIBLE);
        }

        Glide.with(this)
                .load(avatarTpl.replace("USERNAME", r.entity))
                .placeholder(R.drawable.default_pic)
                .error(R.drawable.default_pic)
                .into((ImageView) row.findViewById(R.id.arena_row_avatar));

        row.setOnClickListener(v -> {
            Intent i = new Intent(this, ProfileActivity.class);
            i.putExtra(ProfileActivity.EXTRA_USERNAME, r.entity);
            startActivity(i);
        });
        return row;
    }

    // ---- Routine challenges (Trello #189) -------------------------------------------

    /** "Mobility 14 badge for everyone who completes 10 of 14 days." plus why it isn't AFIT. */
    private String routinePrizeText(ArenaChallenge c) {
        String badge = c.offeredBadges.isEmpty() ? getString(R.string.arena_routine_chip)
                : ArenaLogic.badgeLabel(c.offeredBadges.get(0));
        int days = calendar(c, null, System.currentTimeMillis()).size();
        String prize = c.isScheduled()
                ? getString(R.string.arena_routine_prize_sessions, badge, (int) c.threshold, c.sessions > 0 ? c.sessions : days)
                : getString(R.string.arena_routine_prize, badge, (int) c.threshold, days);
        return prize
                + "\n" + getString(R.string.arena_routine_prize_why)
                + "\n" + getString(R.string.arena_routine_fair_play);
    }

    /** My check-in days: live status first, the stored participant score as fallback. */
    private java.util.List<String> myCompletedDays() {
        if (checkin != null) return checkin.completedDays;
        ArenaChallenge.Participant p = challenge == null ? null : challenge.participant(me);
        return p != null && p.completedDays != null ? p.completedDays : new java.util.ArrayList<>();
    }

    private void loadCheckinStatus() {
        if (challenge == null || !challenge.isRoutine() || me == null || me.isEmpty()) return;
        final String id = challenge.id;
        final int seq = ++statusSeq;
        ArenaApi.getCheckinStatus(this, arenaQueue, id, me, st -> {
            // a late answer for another challenge (or after leaving), or one overtaken by a
            // newer request, is ignored
            if (st == null || seq != statusSeq || isFinishing() || isDestroyed() || challenge == null || !id.equals(challenge.id)) return;
            checkin = st;
            renderRoutine();
            renderAction();
            renderStandings();
        });
    }

    /** "Starts in 25d 06:20:00" before the start, "Ends in …" while running, else the card's text. */
    private String chipTimeText(ArenaChallenge c) {
        long now = System.currentTimeMillis();
        if (ArenaLogic.isUpcoming(c.state, c.startMs, now) && !ArenaLogic.hasEnded(c.endMs, now)) {
            String toStart = ArenaCardAdapter.countdownText(this, c.startMs);
            if (!toStart.isEmpty()) return getString(R.string.arena_starts_in_clock, toStart);   // else it just started
        }
        String left = ArenaLogic.isJoinable(c.state) ? ArenaCardAdapter.countdownText(this, c.endMs) : "";
        return left.isEmpty() ? ArenaCardAdapter.timeText(this, c) : getString(R.string.arena_ends_in_clock, left);
    }

    private void renderRoutine() {
        ArenaChallenge c = challenge;
        View chip = findViewById(R.id.arena_chip_routine);
        View section = findViewById(R.id.arena_routine_section);
        View card = findViewById(R.id.arena_progress_card);
        if (c == null || !c.isRoutine()) {
            chip.setVisibility(View.GONE);
            section.setVisibility(View.GONE);
            card.setVisibility(View.GONE);
            findViewById(R.id.arena_checkin_banner).setVisibility(View.GONE);
            findViewById(R.id.arena_share_button).setVisibility(View.GONE);
            return;
        }
        long now = System.currentTimeMillis();
        renderedDay = ArenaLogic.utcDay(now);
        chip.setVisibility(View.VISIBLE);

        // Today's routine (shown to everyone, joined or not); before the start just "The routine"
        setText(R.id.arena_routine_heading, getString(ArenaLogic.isUpcoming(c.state, c.startMs, now)
                ? R.string.arena_the_routine : R.string.arena_todays_routine));
        ensureRoutine(c);
        section.setVisibility(View.VISIBLE);
        LinearLayout moves = findViewById(R.id.arena_routine_moves);
        stopMoveLoops(moves);
        moves.removeAllViews();
        TextView unavailable = findViewById(R.id.arena_routine_unavailable);
        LinearLayout levels = findViewById(R.id.arena_routine_levels);
        TextView safety = findViewById(R.id.arena_routine_safety);
        View start = findViewById(R.id.arena_routine_start);
        if (routine == null) {
            // A served routine that never loaded: say so (tap to retry), never show
            // another routine's moves in its place.
            setText(R.id.arena_routine_minutes, "");
            levels.setVisibility(View.GONE);
            safety.setVisibility(View.GONE);
            start.setVisibility(View.GONE);
            unavailable.setVisibility(routineFailed ? View.VISIBLE : View.GONE);
            unavailable.setOnClickListener(v -> {
                // nothing to fetch without a routine_id (misconfigured challenge): keep the message
                if (challenge == null || challenge.routineId.isEmpty()) return;
                routineFailed = false;
                renderRoutine();
                loadRoutine();
            });
        } else {
            unavailable.setVisibility(View.GONE);
            start.setVisibility(View.VISIBLE);
            String level = level(c);
            renderLevels(levels, c, level);
            // A translated routine follows the phone's direction; English text stays left to right.
            int dir = routine.isLocalized(level) ? View.TEXT_DIRECTION_FIRST_STRONG : View.TEXT_DIRECTION_LTR;
            setText(R.id.arena_routine_minutes, getString(R.string.arena_routine_minutes, routine.minutes));
            java.util.List<ArenaRoutine.Move> list = routine.moves(level);
            for (int i = 0; i < list.size(); i++) {
                ArenaRoutine.Move m = list.get(i);
                View row = getLayoutInflater().inflate(R.layout.arena_routine_move_row, moves, false);
                ArenaMoveArt.show(row.findViewById(R.id.arena_move_art), routine, m.key, true);
                TextView name = row.findViewById(R.id.arena_move_name);
                name.setTextDirection(dir);
                name.setText(getString(R.string.arena_move_numbered, i + 1, m.name));
                TextView reps = row.findViewById(R.id.arena_move_reps);
                reps.setTextDirection(dir);
                reps.setText(ArenaRoutinePlayerActivity.doseText(this, m));
                final int at = i;
                row.setOnClickListener(v -> openPlayer(at));
                moves.addView(row);
            }
            safety.setTextDirection(dir);
            String safetyText = routine.safety(level);
            safety.setVisibility(safetyText.isEmpty() ? View.GONE : View.VISIBLE);
            safety.setText(getString(R.string.arena_safety_line, safetyText));
        }

        // Your progress (joined only)
        boolean joined = ArenaCardAdapter.isJoined(this, me, c);
        card.setVisibility(joined ? View.VISIBLE : View.GONE);
        if (!joined) {
            findViewById(R.id.arena_checkin_banner).setVisibility(View.GONE);
            findViewById(R.id.arena_share_button).setVisibility(View.GONE);
            return;
        }
        java.util.List<String> done = myCompletedDays();
        boolean sched = c.isScheduled();
        java.util.List<ArenaLogic.DayCell> cells = calendar(c, done, now);
        renderShare(c, done, cells, now);
        if (sched) {
            // Scheduled (#203): only session days are drawn, one row per week.
            int week = ArenaLogic.weekIndex(c.startMs, c.endMs, now);
            setText(R.id.arena_progress_day, week > 0
                    ? getString(R.string.arena_week_of, week, ArenaLogic.weekCount(c.startMs, c.endMs))
                    : getString(R.string.arena_not_started));
        } else {
            int dayIdx = ArenaLogic.dayIndex(c.startMs, c.endMs, now);
            setText(R.id.arena_progress_day, dayIdx > 0 ? getString(R.string.arena_progress_day, dayIdx, cells.size())
                    : getString(R.string.arena_not_started));
        }

        android.widget.GridLayout grid = findViewById(R.id.arena_progress_grid);
        grid.removeAllViews();
        java.util.List<Integer> weekdays = c.weekdays();
        grid.setColumnCount(sched ? Math.max(1, weekdays.size()) : 7);
        float dp = getResources().getDisplayMetrics().density;
        int gap = Math.round(3 * dp);
        // A window that starts mid-week: blank cells keep each weekday in its own column.
        int lead = sched && !cells.isEmpty() ? Math.max(0, weekdays.indexOf(ArenaLogic.utcWeekday(cells.get(0).day))) : 0;
        for (int i = 0; i < lead; i++) {
            View blank = new View(this);
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED),
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Math.round(40 * dp);
            lp.setMargins(gap, gap, gap, gap);
            blank.setLayoutParams(lp);
            blank.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            grid.addView(blank);
        }
        for (ArenaLogic.DayCell cell : cells) {
            TextView tv = new TextView(this);
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED),
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Math.round(40 * dp);
            lp.setMargins(gap, gap, gap, gap);
            tv.setLayoutParams(lp);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setTextSize(13);
            boolean spin = recording && cell.state == ArenaLogic.DAY_TODAY;
            switch (cell.state) {
                case ArenaLogic.DAY_DONE:
                    tv.setBackgroundResource(R.drawable.arena_day_done);
                    tv.setTextColor(getResources().getColor(R.color.text_on_actifit_red));
                    tv.setText("✓");
                    break;
                case ArenaLogic.DAY_TODAY:
                    tv.setBackgroundResource(R.drawable.arena_day_today);
                    tv.setTextColor(getResources().getColor(R.color.md_theme_primary));
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                    tv.setText(spin ? "…" : formatNumber(cell.n));
                    break;
                case ArenaLogic.DAY_MISSED:
                    tv.setBackgroundResource(R.drawable.arena_day_missed);
                    tv.setTextColor(getResources().getColor(R.color.md_theme_textSecondary));
                    tv.setText("·");
                    break;
                default:
                    tv.setBackgroundResource(R.drawable.arena_day_future);
                    tv.setTextColor(getResources().getColor(R.color.md_theme_textSecondary));
                    tv.setText(formatNumber(cell.n));
            }
            int cd;
            if (sched) {
                switch (cell.state) {
                    case ArenaLogic.DAY_DONE: cd = R.string.arena_session_cd_done; break;
                    case ArenaLogic.DAY_MISSED: cd = R.string.arena_session_cd_missed; break;
                    case ArenaLogic.DAY_TODAY: cd = R.string.arena_session_cd_today; break;
                    default: cd = R.string.arena_session_cd_future;
                }
                tv.setContentDescription(getString(cd, cell.n, sessionDayLabel(cell.day)));
            } else {
                switch (cell.state) {
                    case ArenaLogic.DAY_DONE: cd = R.string.arena_day_cd_done; break;
                    case ArenaLogic.DAY_MISSED: cd = R.string.arena_day_cd_missed; break;
                    case ArenaLogic.DAY_TODAY: cd = R.string.arena_day_cd_today; break;
                    default: cd = R.string.arena_day_cd_future;
                }
                tv.setContentDescription(getString(cd, cell.n));
            }
            grid.addView(tv);
        }

        boolean today = ArenaLogic.checkedInToday(done, now);
        int left = ArenaLogic.daysLeft(cells);
        setText(R.id.arena_stat_done, formatNumber(done.size()));
        setText(R.id.arena_stat_done_label, getResources().getQuantityString(
                sched ? R.plurals.arena_sessions_done : R.plurals.arena_days_done, done.size()));
        setText(R.id.arena_stat_streak, "🔥 " + formatNumber(streakOf(c, done, now)));
        setText(R.id.arena_stat_streak_label, getString(sched ? R.string.arena_session_streak : R.string.arena_day_streak));
        setText(R.id.arena_stat_left, formatNumber(left));
        setText(R.id.arena_stat_left_label, getResources().getQuantityString(sched
                ? (today ? R.plurals.arena_sessions_to_go : R.plurals.arena_sessions_left)
                : (today ? R.plurals.arena_days_to_go : R.plurals.arena_days_left), left));
        View leave = findViewById(R.id.arena_progress_leave);
        boolean live = ArenaLogic.isJoinable(c.state) && !ArenaLogic.hasEnded(c.endMs, now);
        leave.setVisibility(live ? View.VISIBLE : View.GONE);
        leave.setEnabled(!acting && !recording);
        if (!today && !recording) findViewById(R.id.arena_checkin_banner).setVisibility(View.GONE);
    }

    /**
     * The sticky action bar for a joined routine challenge (design states B-E). Returns
     * false for anything else, so the regular Join/Leave bar is drawn instead.
     */
    private boolean renderRoutineAction(ArenaChallenge c) {
        if (c == null || !c.isRoutine() || !ArenaCardAdapter.isJoined(this, me, c)) return false;
        long now = System.currentTimeMillis();
        // A check-in still signing or confirming keeps its spinner past the cutoff (and past
        // midnight); one that failed keeps saying so once the session has closed.
        boolean inFlight = acting || recording;
        boolean failed = failedThisSession(now);
        // where check-in is open (or closing this minute) only today's failure is this session's
        boolean failedToday = failed && ArenaLogic.utcDay(recordingStartedAt).equals(ArenaLogic.utcDay(now));
        if (!ArenaLogic.checkinOpen(c.state, c.startMs, c.endMs, now)) {
            // Before the window opens or after it closes: no check-in, just say so.
            actionButton.setVisibility(View.GONE);
            actionStatus.setText(inFlight ? getString(R.string.arena_recording)
                    : failed ? getString(R.string.arena_checkin_failed)
                    : ArenaLogic.hasEnded(c.endMs, now) || !ArenaLogic.isJoinable(c.state)
                    ? getString(R.string.arena_closed) : getString(R.string.arena_not_started));
            actionStatus.setVisibility(View.VISIBLE);
            actionBar.setVisibility(View.VISIBLE);
            return true;
        }
        boolean today = ArenaLogic.checkedInToday(myCompletedDays(), now);
        renderedCutoff = ArenaLogic.inCheckinCutoff(now);
        if (renderedCutoff && c.isScheduled() && !today && !inFlight
                && ArenaLogic.isSessionDay(c.startMs, c.endMs, now, c.weekdays(), c.sessions)) {
            // Last minute before 00:00 UTC on a session day: a check-in now could land on the next day.
            actionButton.setVisibility(View.GONE);
            actionStatus.setText(failedToday ? R.string.arena_checkin_failed : R.string.arena_status_cutoff);
            actionStatus.setVisibility(View.VISIBLE);
            actionBar.setVisibility(View.VISIBLE);
            return true;
        }
        if (c.isScheduled() && !today && !inFlight
                && !ArenaLogic.sessionOpen(c.state, c.startMs, c.endMs, now, c.weekdays(), c.sessions)) {
            // Not a session day (#203): no check-in, just when the next session is.
            ArenaLogic.DayCell next = ArenaLogic.nextSession(calendar(c, myCompletedDays(), now), false);
            actionButton.setVisibility(View.GONE);
            actionStatus.setText(failed ? getString(R.string.arena_checkin_failed)
                    : next != null ? getString(R.string.arena_status_rest_day, sessionDayLabel(next.day))
                    : getString(R.string.arena_status_no_sessions_left));
            actionStatus.setVisibility(View.VISIBLE);
            actionBar.setVisibility(View.VISIBLE);
            return true;
        }
        String reset = resetTimeText(now);
        actionButton.setVisibility(View.VISIBLE);
        actionStatus.setVisibility(View.VISIBLE);
        // A check-in before the join is indexed would be refused (not a participant yet).
        boolean joinPending = ArenaPendingStore.resolve(this, me, c.id, c.serverJoined)
                == ArenaLogic.Membership.PENDING_JOIN;
        if (joinPending && !recording && !today) {
            actionStatus.setText(R.string.arena_join_pending);
            actionButton.setText(R.string.arena_mark_today_done);
            actionButton.setEnabled(false);
        } else if (recording) {
            actionStatus.setText(R.string.arena_recording);
            actionButton.setText(R.string.arena_recording);
            actionButton.setEnabled(false);
        } else if (today && c.isScheduled()) {
            ArenaLogic.DayCell next = ArenaLogic.nextSession(calendar(c, myCompletedDays(), now), false);
            actionStatus.setText(next != null ? getString(R.string.arena_status_session_done, sessionDayLabel(next.day))
                    : getString(R.string.arena_status_last_session_done));
            actionButton.setText(R.string.arena_done_today);
            actionButton.setEnabled(false);
        } else if (today) {
            actionStatus.setText(getString(R.string.arena_status_checked, reset));
            actionButton.setText(R.string.arena_done_today);
            actionButton.setEnabled(false);
        } else if (failedToday) {
            actionStatus.setText(R.string.arena_checkin_failed);
            actionButton.setText(R.string.arena_try_again);
            actionButton.setEnabled(!acting);
        } else if (c.isScheduled()) {
            // A session day not done yet: say when it closes, and that it can't be made up.
            actionStatus.setText(getString(R.string.arena_status_session_closes,
                    "\u2068" + reset + " (00:00 UTC)\u2069"));
            actionButton.setText(acting ? getString(R.string.arena_working) : getString(R.string.arena_mark_today_done));
            actionButton.setEnabled(!acting);
        } else {
            actionStatus.setText(getString(R.string.arena_status_not_checked, reset));
            actionButton.setText(acting ? getString(R.string.arena_working) : getString(R.string.arena_mark_today_done));
            actionButton.setEnabled(!acting);
        }
        actionButton.setAlpha(actionButton.isEnabled() ? 1f : 0.5f);
        actionBar.setVisibility(View.VISIBLE);
        return true;
    }

    /** The next 00:00 UTC in the viewer's local time, e.g. "02:00". */
    private String resetTimeText(long now) {
        long next = (Math.floorDiv(now, 86400000L) + 1) * 86400000L;
        return android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(next));
    }

    private void openPlayer(int start) {
        if (challenge == null || !challenge.isRoutine() || routine == null) return;
        long now = System.currentTimeMillis();
        boolean canCheckIn = ArenaPendingStore.resolve(this, me, challenge.id, challenge.serverJoined)
                == ArenaLogic.Membership.JOINED
                && ArenaLogic.sessionOpen(challenge.state, challenge.startMs, challenge.endMs, now, challenge.weekdays(), challenge.sessions)
                && !ArenaLogic.checkedInToday(myCompletedDays(), now) && !recording && !acting;
        playerLauncher.launch(ArenaRoutinePlayerActivity.intent(this, challenge.metric, challenge.routineId,
                level(challenge), start, canCheckIn));
    }

    // ---- Served routines, levels and schedules (#203) ----------------------------------

    /** Which routine a challenge uses: its routine_id, else the bundled one for its metric. */
    private static String routineKey(ArenaChallenge c) {
        return c.routineId.isEmpty() ? "metric:" + c.metric : c.routineId;
    }

    /** Point {@link #routine} at this challenge's routine (cached copy or bundled). */
    private void ensureRoutine(ArenaChallenge c) {
        String key = c.id + "|" + routineKey(c);
        if (key.equals(routineFor)) return;
        routineFor = key;
        routine = ArenaRoutineStore.current(this, c.routineId, c.metric);
        // no routine_id and no bundled routine for the metric: nothing will load, say so
        routineFailed = routine == null && c.routineId.isEmpty();
    }

    /** Revalidate a served routine; the section redraws when it changes or fails to load. */
    private void loadRoutine() {
        ArenaChallenge c = challenge;
        if (c == null || !c.isRoutine() || c.routineId.isEmpty()) return;
        ensureRoutine(c);
        final String key = routineFor;
        ArenaRoutineStore.refresh(this, arenaQueue, c.routineId, r -> {
            if (isFinishing() || isDestroyed() || !key.equals(routineFor)) return;
            if (r != null) {
                routine = r;
                routineFailed = false;
            } else if (routine == null) {
                routineFailed = true;   // a cached copy, if any, stays on screen
            } else {
                return;
            }
            renderRoutine();
        });
    }

    /** The level to show: the user's pick for this routine if it offers it, else its default. */
    private String level(ArenaChallenge c) {
        return routine == null ? null : routine.resolveLevel(ArenaRoutineStore.level(this, routineKey(c)));
    }

    private void renderLevels(LinearLayout box, ArenaChallenge c, String selected) {
        box.removeAllViews();
        if (!routine.hasLevels()) {
            box.setVisibility(View.GONE);
            return;
        }
        box.setVisibility(View.VISIBLE);
        float dp = getResources().getDisplayMetrics().density;
        for (String lv : ArenaRoutine.LEVEL_ORDER) {
            if (!routine.levels.containsKey(lv)) continue;
            TextView pill = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(48 * dp), 1f);
            if (box.getChildCount() > 0) lp.setMarginStart(Math.round(6 * dp));
            pill.setLayoutParams(lp);
            pill.setGravity(android.view.Gravity.CENTER);
            pill.setTextSize(14);
            boolean on = lv.equals(selected);
            pill.setBackgroundResource(on ? R.drawable.arena_day_done : R.drawable.arena_day_future);
            pill.setTextColor(getResources().getColor(on ? R.color.text_on_actifit_red : R.color.md_theme_onSurface));
            if (on) pill.setTypeface(Typeface.DEFAULT_BOLD);
            String label = getString(levelLabel(lv));
            pill.setText(label);
            pill.setContentDescription(getString(R.string.arena_level_label) + ": " + label);
            pill.setSelected(on);
            pill.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setClassName(android.widget.Button.class.getName());   // read as a button
                }
            });
            pill.setOnClickListener(v -> {
                if (on) return;
                ArenaRoutineStore.saveLevel(this, routineKey(c), lv);
                renderRoutine();
            });
            box.addView(pill);
        }
    }

    private static int levelLabel(String level) {
        switch (level) {
            case ArenaRoutine.LEVEL_EASY: return R.string.arena_level_easy;
            case ArenaRoutine.LEVEL_HARD: return R.string.arena_level_hard;
            default: return R.string.arena_level_standard;
        }
    }

    /** The challenge's calendar: session days on a schedule, every day otherwise. */
    private static java.util.List<ArenaLogic.DayCell> calendar(ArenaChallenge c, java.util.Collection<String> done, long now) {
        return ArenaLogic.sessionCells(c.startMs, c.endMs, done, now, c.weekdays(), c.sessions);
    }

    /** Streak in sessions on a schedule, in days otherwise. */
    private static int streakOf(ArenaChallenge c, java.util.Collection<String> done, long now) {
        return c.isScheduled() ? ArenaLogic.sessionStreak(calendar(c, done, now))
                : ArenaLogic.currentStreak(done, ArenaLogic.streakClock(c.endMs, now));
    }

    /** "Wed, 6 Jan" in the phone's language for a UTC day key. */
    private String sessionDayLabel(String day) {
        try {
            java.util.Locale loc = getResources().getConfiguration().getLocales().get(0);
            String pattern = android.text.format.DateFormat.getBestDateTimePattern(loc, "EEEdMMM");
            return java.time.format.DateTimeFormatter.ofPattern(pattern, loc).format(java.time.LocalDate.parse(day));
        } catch (Exception e) {
            return day;
        }
    }

    private void onLeaveRoutine() {
        if (acting || recording) return;
        joinOrLeave();
    }

    /**
     * Sign + broadcast today's `checkin` op, then poll the status route until the tailer
     * has indexed it (checked_in_today) or we give up after about a minute. A repeat on the
     * same UTC day is a no-op on the backend, so "Try again" is always safe. Not stored in
     * ArenaPendingStore (see ArenaApi.checkin).
     */
    private void checkIn() {
        if (challenge == null) { pendingCheckin = true; return; }   // run once the challenge loads
        if (acting || recording) return;
        if (me == null || me.isEmpty()) {
            openLogin();
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (!ArenaLogic.sessionOpen(challenge.state, challenge.startMs, challenge.endMs, nowMs,
                challenge.weekdays(), challenge.sessions)) {
            // e.g. the player was finished in the last minute of a session day: say why
            if (challenge.isScheduled() && ArenaLogic.inCheckinCutoff(nowMs) && ArenaLogic.isSessionDay(
                    challenge.startMs, challenge.endMs, nowMs, challenge.weekdays(), challenge.sessions)) {
                android.widget.Toast.makeText(this, R.string.arena_status_cutoff, android.widget.Toast.LENGTH_LONG).show();
            }
            renderAction();
            return;
        }
        if (ArenaPendingStore.resolve(this, me, challenge.id, challenge.serverJoined)
                == ArenaLogic.Membership.PENDING_JOIN) return;   // not a participant on chain yet
        final String id = challenge.id;
        acting = true;
        checkinFailed = false;
        recordingStartedAt = System.currentTimeMillis();   // before signing: the day this check-in is for
        renderAction();
        ArenaApi.checkin(this, arenaQueue, me, id, success -> {
            acting = false;
            if (isFinishing() || isDestroyed()) return;
            if (!success) {
                checkinFailed = true;
                renderRoutine();
                renderAction();
                return;
            }
            recording = true;
            final int run = ++pollRun;
            final long started = recordingStartedAt;
            showRecordingBanner();
            renderRoutine();
            renderAction();
            poller.postDelayed(() -> pollCheckin(id, run, started), ArenaLogic.CHECKIN_POLL_MS);
        });
    }

    private void pollCheckin(String id, int run, long started) {
        if (run != pollRun || isFinishing() || isDestroyed()) return;
        ++statusSeq;   // any older status request in flight must not overwrite what this poll finds
        ArenaApi.getCheckinStatus(this, arenaQueue, id, me, st -> {
            // cancelled (destroyed / a newer check-in) while the request was in flight
            if (run != pollRun || isFinishing() || isDestroyed()) return;
            if (st != null && ArenaLogic.checkinConfirmed(st.checkedInToday, st.completedDays, started)
                    && challenge != null && id.equals(challenge.id)) {
                checkin = st;
                recording = false;
                pollRun++;
                showRecordedBanner(started);
                load();   // refresh participants (standings); my row already uses live status
                return;
            }
            if (System.currentTimeMillis() - started >= ArenaLogic.CHECKIN_POLL_LIMIT_MS) {
                recording = false;
                checkinFailed = true;
                pollRun++;
                findViewById(R.id.arena_checkin_banner).setVisibility(View.GONE);
                renderRoutine();
                renderAction();
                return;
            }
            poller.postDelayed(() -> pollCheckin(id, run, started), ArenaLogic.CHECKIN_POLL_MS);
        });
    }

    /** After a recreate: keep confirming an in-flight check-in, or run the check-in the
     *  player asked for before the challenge had loaded. Runs once per load. */
    private void resumeAfterRecreate() {
        if (recording && pollRun == 0 && recordingStartedAt > 0) {
            final int run = ++pollRun;
            final String id = challenge.id;
            showRecordingBanner();
            renderRoutine();
            renderAction();
            poller.post(() -> pollCheckin(id, run, recordingStartedAt));
        } else if (pendingCheckin) {
            pendingCheckin = false;
            checkIn();
        }
    }

    private void stopPolling() {
        pollRun++;
        poller.removeCallbacksAndMessages(null);
    }

    /** A failed check-in from today or yesterday (UTC): the session that just closed. An
     *  older failure isn't shown, e.g. on a later rest day, nor one the chain indexed after
     *  we gave up polling. */
    private boolean failedThisSession(long now) {
        if (!checkinFailed || recordingStartedAt <= 0) return false;
        String day = ArenaLogic.utcDay(recordingStartedAt);
        if (myCompletedDays().contains(day)) return false;
        return day.equals(ArenaLogic.utcDay(now)) || day.equals(ArenaLogic.utcDay(now - 86400000L));
    }

    /** Design M3: an honest "recording" banner while the check-in is being confirmed. */
    private void showRecordingBanner() {
        TextView banner = findViewById(R.id.arena_checkin_banner);
        banner.setText(getString(R.string.arena_two_lines, getString(R.string.arena_recording_banner_title), getString(R.string.arena_recording_banner_body)));
        banner.setVisibility(View.VISIBLE);
    }

    /** {@code sentMs}: when the check-in was sent; its UTC day is the one recorded. */
    private void showRecordedBanner(long sentMs) {
        long now = System.currentTimeMillis();
        int streak = streakOf(challenge, myCompletedDays(), now);
        String recorded, streakLine;
        if (challenge.isScheduled()) {
            int session = 0;
            String todayKey = ArenaLogic.utcDay(sentMs);
            for (ArenaLogic.DayCell cell : calendar(challenge, myCompletedDays(), now)) {
                if (cell.day.equals(todayKey)) session = cell.n;
            }
            recorded = getString(R.string.arena_session_recorded, session);
            streakLine = getString(R.string.arena_session_streak_line, streak);
        } else {
            recorded = getString(R.string.arena_checkin_recorded, ArenaLogic.dayIndex(challenge.startMs, challenge.endMs, sentMs));
            streakLine = getString(R.string.arena_streak_line, streak);
        }
        TextView banner = findViewById(R.id.arena_checkin_banner);
        banner.setText(getString(R.string.arena_two_lines, recorded, streakLine));
        banner.setVisibility(View.VISIBLE);
        renderRoutine();
        renderAction();
    }

    // ---- Share your check-in (optional short post) -------------------------------------

    /**
     * Offer the share once today's check-in is on record (never before, so it can't hold the
     * check-in up), until it's been shared. Day n/total: the session n of the scheduled
     * sessions, or day n of the window.
     */
    /** A share is signing/broadcasting: no second one (no duplicate reply) until it settles. */
    private boolean sharing = false;

    private void renderShare(ArenaChallenge c, java.util.List<String> done, java.util.List<ArenaLogic.DayCell> cells, long now) {
        Button share = findViewById(R.id.arena_share_button);
        String today = ArenaLogic.utcDay(now);
        int n = 0;
        for (ArenaLogic.DayCell cell : cells) if (cell.day.equals(today)) n = cell.n;
        boolean show = n > 0 && done.contains(today) && !recording && !sharing
                && !sharePrefs().getBoolean(ArenaShare.sharedKey(me, c.id, today), false);
        share.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        final int day = n, total = cells.size();
        share.setOnClickListener(v -> openShare(c, day, total, today));
    }

    private void openShare(ArenaChallenge c, int day, int total, String today) {
        String level = level(c);
        String detail = "";
        // the served routine's titles: the bot strips a detail that is one, alone or with a level name
        java.util.List<String> titles = new java.util.ArrayList<>();
        if (routine != null) {
            detail = routine.title(level);
            titles.add(routine.title);
            titles.add(detail);
            if (routine.hasLevels() && level != null) detail += " (" + getString(levelLabel(level)) + ")";
        }
        String text = ArenaShare.body(getString(c.isScheduled() ? R.string.arena_share_head_session : R.string.arena_share_head,
                        day, total, c.title),
                detail, getString(R.string.arena_share_join));

        View form = getLayoutInflater().inflate(R.layout.arena_share_dialog, null);
        android.widget.EditText input = form.findViewById(R.id.arena_share_text);
        input.setText(text);
        android.widget.RadioButton waves = form.findViewById(R.id.arena_share_waves);
        android.widget.ProgressBar progress = form.findViewById(R.id.arena_share_progress);
        android.widget.TextView hint = form.findViewById(R.id.arena_share_hint);

        androidx.appcompat.app.AlertDialog dlg = ActifitDialog.builder(this)
                .setTitle(R.string.arena_share_button)
                .setView(form)
                .setPositiveButton(R.string.arena_share_post, null)   // wired below so it stays open while posting
                .setCloseButton(null)
                .create();
        dlg.show();
        Button post = dlg.getButton(DialogInterface.BUTTON_POSITIVE);
        // Post only once the text would pass the Spotlight bot's quality check (the untouched prefill never does)
        // (checks the trimmed text, as posted; the hint only changes when it differs, so TalkBack isn't re-read per key)
        Runnable check = () -> {
            ArenaSpotlightQuality.Hint h = ArenaSpotlightQuality.hint(input.getText().toString().trim(), text, titles);
            int res = h == null ? 0 : shareHint(h);
            if (!Integer.valueOf(res).equals(hint.getTag())) {
                hint.setTag(res);
                hint.setVisibility(h == null ? View.GONE : View.VISIBLE);
                if (h != null) hint.setText(res);
            }
            post.setEnabled(h == null && !sharing);
        };
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) { check.run(); }
        });
        check.run();
        post.setOnClickListener(b -> {
            String body = input.getText().toString().trim();
            sharing = true;
            dlg.setCancelable(false);
            b.setEnabled(false);
            input.setEnabled(false);
            dlg.getButton(DialogInterface.BUTTON_NEGATIVE).setEnabled(false);
            progress.setVisibility(View.VISIBLE);
            final String user = me;
            postShare(c, day, body, waves.isChecked(), progress, ok -> {
                sharing = false;
                // saved before the UI checks: a share that lands after a rotate still counts
                if (ok) sharePrefs().edit().putBoolean(ArenaShare.sharedKey(user, c.id, today), true).apply();
                if (isFinishing() || isDestroyed()) return;
                android.widget.Toast.makeText(this, ok ? R.string.arena_share_posted : R.string.arena_share_failed,
                        android.widget.Toast.LENGTH_LONG).show();
                if (ok) {
                    dlg.dismiss();
                    findViewById(R.id.arena_share_button).setVisibility(View.GONE);
                    return;
                }
                progress.setVisibility(View.GONE);
                dlg.setCancelable(true);
                input.setEnabled(true);
                check.run();
                dlg.getButton(DialogInterface.BUTTON_NEGATIVE).setEnabled(true);
            });
        });
    }

    private static int shareHint(ArenaSpotlightQuality.Hint h) {
        switch (h) {
            case GENERIC: return R.string.arena_share_hint_generic;
            case REAL: return R.string.arena_share_hint_real;
            default: return R.string.arena_share_hint_more;
        }
    }

    private android.content.SharedPreferences sharePrefs() {
        return getApplicationContext().getSharedPreferences("actifitSets", MODE_PRIVATE);
    }

    /** Reply under the newest ecency.waves / peak.snaps container post, then sign + broadcast. */
    private void postShare(ArenaChallenge c, int day, String body, boolean toWaves,
                           android.widget.ProgressBar progress, java.util.function.Consumer<Boolean> done) {
        final String user = me;
        new Thread(() -> {
            try {
                JSONObject params = new JSONObject();
                params.put("sort", "posts");
                params.put("account", getString(toWaves ? R.string.ecency_waves_account : R.string.peakd_snaps_account));
                params.put("limit", 1);
                params.put("observer", "");
                org.json.JSONArray posts = new HiveRequests(this).getAccountPosts(params);
                if (posts.length() == 0) throw new IllegalStateException("no container post");
                JSONObject container = posts.getJSONObject(0);

                String version = null;
                try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
                catch (Exception ignored) { }
                JSONObject op = new JSONObject();
                op.put("author", user);
                op.put("permlink", ArenaShare.permlink(toWaves, user, System.currentTimeMillis()));
                op.put("title", "");
                op.put("body", body);
                op.put("parent_author", container.getString("author"));
                op.put("parent_permlink", container.getString("permlink"));
                op.put("json_metadata", ArenaShare.metadata(
                        ArenaShare.seriesId(c.parentId, c.id), c.id, day, version).toString());

                Utils.queryAPI(this, user, "comment", op, progress, new Utils.APIResponseListener() {
                    @Override public void onResponse(boolean success) { runOnUiThread(() -> done.accept(success)); }
                    @Override public void onError(String errorMessage) { runOnUiThread(() -> done.accept(false)); }
                }, this);
            } catch (Exception e) {
                runOnUiThread(() -> done.accept(false));
            }
        }).start();
    }

    /** Ranked by days completed; ties share a rank; my row uses the live status. */
    private void renderRoutineStandings(LinearLayout container, TextView empty, TextView updated) {
        long now = System.currentTimeMillis();
        java.util.List<ArenaChallenge.Participant> active = new java.util.ArrayList<>();
        for (ArenaChallenge.Participant p : challenge.participants) if (p.isActive()) active.add(p);
        final java.util.Map<String, java.util.List<String>> daysOf = new java.util.HashMap<>();
        for (ArenaChallenge.Participant p : active) {
            boolean mine = p.entity.equals(me) && checkin != null;
            daysOf.put(p.entity, mine ? checkin.completedDays
                    : p.completedDays != null ? p.completedDays : java.util.Collections.emptyList());
        }
        final java.util.Map<String, Double> scoreOf = new java.util.HashMap<>();
        for (ArenaChallenge.Participant p : active) {
            boolean hasDays = (p.entity.equals(me) && checkin != null) || p.completedDays != null;
            scoreOf.put(p.entity, hasDays ? (double) daysOf.get(p.entity).size() : p.scoreVerified);
        }
        java.util.Collections.sort(active, (a, b) -> {
            int cmp = Double.compare(scoreOf.get(b.entity), scoreOf.get(a.entity));
            return cmp != 0 ? cmp : a.entity.compareTo(b.entity);
        });
        updated.setText(challenge.isScheduled() ? R.string.arena_ranked_by_sessions : R.string.arena_ranked_by_days);
        updated.setVisibility(View.VISIBLE);
        if (active.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);
        double[] scores = new double[active.size()];
        for (int i = 0; i < scores.length; i++) scores[i] = scoreOf.get(active.get(i).entity);
        int[] ranks = ArenaLogic.sharedRanks(scores);
        boolean mineShown = false;
        for (int i = 0; i < active.size(); i++) {
            ArenaChallenge.Participant p = active.get(i);
            boolean isMe = p.entity.equals(me);
            if (i >= MAX_STANDING_ROWS && !(isMe && !mineShown)) continue;
            if (isMe) mineShown = true;
            View row = getLayoutInflater().inflate(R.layout.arena_routine_standing_row, container, false);
            TextView rank = row.findViewById(R.id.arena_rrow_rank);
            rank.setText(formatNumber(ranks[i]));
            if (ranks[i] <= 3) rank.setTextColor(getResources().getColor(R.color.md_theme_primary));
            TextView name = row.findViewById(R.id.arena_rrow_name);
            name.setText(isMe ? getString(R.string.arena_you_suffix, "@" + p.entity) : "@" + p.entity);
            if (isMe) {
                name.setTypeface(name.getTypeface(), Typeface.BOLD);
                row.setBackgroundResource(R.drawable.profile_stat_tile);
            }
            ((TextView) row.findViewById(R.id.arena_rrow_days)).setText(formatNumber(scores[i]));
            int streak = streakOf(challenge, daysOf.get(p.entity), now);
            ((TextView) row.findViewById(R.id.arena_rrow_streak)).setText(streak > 0 ? "🔥 " + formatNumber(streak) : "–");
            final String entity = p.entity;
            row.setOnClickListener(v -> {
                Intent in = new Intent(this, ProfileActivity.class);
                in.putExtra(ProfileActivity.EXTRA_USERNAME, entity);
                startActivity(in);
            });
            container.addView(row);
        }
    }

    private String durationText(ArenaChallenge c) {
        int[] d = ArenaLogic.duration(c.startMs, c.endMs);
        if (d == null) return "";
        int plural = d[0] == ArenaLogic.UNIT_WEEKS ? R.plurals.arena_duration_weeks
                : d[0] == ArenaLogic.UNIT_MONTHS ? R.plurals.arena_duration_months
                : R.plurals.arena_duration_days;
        return getResources().getQuantityString(plural, d[1], d[1]);
    }

    private String scoredByText(ArenaChallenge c) {
        switch (c.metric) {
            case "activity_count": return getString(R.string.arena_metric_activity);
            case "steps": return getString(R.string.arena_metric_steps);
            case "distance": return getString(R.string.arena_metric_distance);
            case ArenaLogic.METRIC_ROUTINE: return getString(R.string.arena_metric_days);
            case ArenaLogic.METRIC_ROUTINE_SESSIONS: return getString(R.string.arena_metric_sessions);
            case "goal_hit":
                // The target moves between instances, so it always comes from the challenge.
                return c.threshold > 0
                        ? getString(R.string.arena_metric_goal_target, formatNumber(c.threshold))
                        : getString(R.string.arena_metric_goal);
            default: return ArenaLogic.humanize(c.metric);
        }
    }

    private static String formatNumber(double n) {
        NumberFormat f = NumberFormat.getInstance();
        f.setMaximumFractionDigits(2);
        return f.format(n);
    }

    private void setText(int id, CharSequence text) {
        ((TextView) findViewById(id)).setText(text);
    }
}
