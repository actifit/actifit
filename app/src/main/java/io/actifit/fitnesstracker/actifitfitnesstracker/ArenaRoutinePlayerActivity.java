package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

/**
 * Guided routine player (Trello #189, design "Mobile 2"; #203 served routines). One move
 * per screen with Back / Next. Purely client-side: stepping through moves records nothing.
 * Hold moves get a countdown (sets, side switch, rest). On the last move the primary
 * button hands off to the check-in by finishing with {@link #EXTRA_CHECKIN} set, but only
 * when the caller says a check-in is possible today ({@link #EXTRA_CAN_CHECKIN}).
 */
public class ArenaRoutinePlayerActivity extends BaseActivity {

    public static final String EXTRA_METRIC = "metric";
    public static final String EXTRA_ROUTINE_ID = "routine_id";
    public static final String EXTRA_LEVEL = "level";
    public static final String EXTRA_START = "start";
    public static final String EXTRA_CAN_CHECKIN = "can_checkin";
    /** Result extra: the user tapped "Finish & mark today done". */
    public static final String EXTRA_CHECKIN = "checkin";

    private static final String STATE_INDEX = "index";
    private static final String STATE_PHASE = "timer_phase";
    private static final String STATE_REMAINING = "timer_remaining";
    private static final String STATE_FINISHED = "timer_finished";
    private static final long TICK_MS = 200L;

    private ArenaRoutine routine;
    private String level;
    private List<ArenaRoutine.Move> moves;
    private int index;
    private boolean canCheckIn;

    // Hold timer for the current move (empty plan for a reps move)
    private List<ArenaHoldPlan.Phase> phases = Collections.emptyList();
    private int phase;
    private boolean running;
    private boolean finished;
    private long endAt;          // elapsedRealtime the running phase ends
    private long remainingMs;    // while paused
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::onTick;
    private ToneGenerator tone;

    public static Intent intent(Context ctx, String metric, String routineId, String level, int start, boolean canCheckIn) {
        return new Intent(ctx, ArenaRoutinePlayerActivity.class)
                .putExtra(EXTRA_METRIC, metric)
                .putExtra(EXTRA_ROUTINE_ID, routineId)
                .putExtra(EXTRA_LEVEL, level)
                .putExtra(EXTRA_START, start)
                .putExtra(EXTRA_CAN_CHECKIN, canCheckIn);
    }

    /** Drawable for a move key (placeholder line art generated from the web's SVGs). */
    public static int artRes(String key) {
        switch (key) {
            case "couch-knee-drop": return R.drawable.arena_move_couch_knee_drop;
            case "figure4-hip-thrust": return R.drawable.arena_move_figure4_hip_thrust;
            case "seated-windshield-wipers": return R.drawable.arena_move_seated_windshield_wipers;
            case "couch-hip-lift": return R.drawable.arena_move_couch_hip_lift;
            case "tabletop-kicks": return R.drawable.arena_move_tabletop_kicks;
            default: return 0;
        }
    }

    /** "20 each side", "3 × 30 s hold, each side": the bundled text, or built from the dose. */
    static String doseText(Context ctx, ArenaRoutine.Move m) {
        if (m.reps != null) return m.reps;
        ArenaRoutine.Dose d = m.dose;
        if (d == null) return "";
        String one = d.isHold()
                ? ctx.getString(d.perSide ? R.string.arena_dose_hold_side : R.string.arena_dose_hold, d.value)
                : ctx.getString(d.perSide ? R.string.arena_dose_reps_side : R.string.arena_dose_reps, d.value);
        return d.sets > 1 ? ctx.getString(R.string.arena_dose_sets, d.sets, one) : one;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        routine = ArenaRoutineStore.current(this, in.getStringExtra(EXTRA_ROUTINE_ID), in.getStringExtra(EXTRA_METRIC));
        level = routine == null ? null : routine.resolveLevel(in.getStringExtra(EXTRA_LEVEL));
        moves = routine == null ? null : routine.moves(level);
        if (moves == null || moves.isEmpty()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_arena_routine_player);
        // A translated routine follows the phone's direction; English text stays left to right.
        findViewById(R.id.arena_player_text).setLayoutDirection(routine.isLocalized(level)
                ? View.LAYOUT_DIRECTION_LOCALE : View.LAYOUT_DIRECTION_LTR);
        canCheckIn = in.getBooleanExtra(EXTRA_CAN_CHECKIN, false);
        int start = savedInstanceState != null ? savedInstanceState.getInt(STATE_INDEX)
                : in.getIntExtra(EXTRA_START, 0);
        index = Math.max(0, Math.min(start, moves.size() - 1));

        findViewById(R.id.arena_player_close).setOnClickListener(v -> finish());
        findViewById(R.id.arena_player_back).setOnClickListener(v -> {
            if (index > 0) {
                index--;
                resetTimer();
                render();
            }
        });
        findViewById(R.id.arena_player_next).setOnClickListener(v -> {
            if (index < moves.size() - 1) {
                index++;
                resetTimer();
                render();
            } else if (canCheckIn) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_CHECKIN, true));
                finish();
            } else {
                finish();
            }
        });
        findViewById(R.id.arena_timer_toggle).setOnClickListener(v -> onToggle());
        findViewById(R.id.arena_timer_skip).setOnClickListener(v -> {
            if (!finished) advance(false);
        });

        resetTimer();
        if (savedInstanceState != null && !phases.isEmpty()) {
            phase = Math.max(0, Math.min(savedInstanceState.getInt(STATE_PHASE), phases.size() - 1));
            remainingMs = savedInstanceState.getLong(STATE_REMAINING, remainingMs);
            finished = savedInstanceState.getBoolean(STATE_FINISHED, false);
            // a rotation pauses the timer; one tap resumes it
        }
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_INDEX, index);
        out.putInt(STATE_PHASE, phase);
        out.putLong(STATE_REMAINING, running ? Math.max(0, endAt - SystemClock.elapsedRealtime()) : remainingMs);
        out.putBoolean(STATE_FINISHED, finished);
    }

    @Override
    protected void onStop() {
        pause();   // leaving the screen pauses a hold rather than letting it run out unseen
        renderTimer();
        super.onStop();
    }

    private void render() {
        ArenaRoutine.Move m = moves.get(index);
        int total = moves.size();
        ((TextView) findViewById(R.id.arena_player_count)).setText(getString(R.string.arena_routine_move_of, index + 1, total));
        int left = (int) Math.max(1, Math.round(routine.minutes * (total - index) / (double) total));
        ((TextView) findViewById(R.id.arena_player_left)).setText(getString(R.string.arena_routine_min_left, left));

        LinearLayout bar = findViewById(R.id.arena_player_bar);
        bar.removeAllViews();
        int gap = Math.round(6 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < total; i++) {
            View seg = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i < total - 1) lp.setMarginEnd(gap);
            seg.setLayoutParams(lp);
            seg.setBackgroundResource(i <= index ? R.drawable.arena_day_done : R.drawable.arena_day_missed);
            bar.addView(seg);
        }

        ArenaMoveArt.show(findViewById(R.id.arena_player_art), routine, m.key, false);
        ((TextView) findViewById(R.id.arena_player_focus)).setText(m.focus);
        ((TextView) findViewById(R.id.arena_player_name)).setText(m.name);
        String dose = doseText(this, m);
        if (m.dose != null && m.dose.sets > 1 && m.dose.restS > 0) {
            dose = getString(R.string.arena_two_lines, dose, getString(R.string.arena_dose_rest, m.dose.restS));
        }
        ((TextView) findViewById(R.id.arena_player_reps)).setText(dose);
        StringBuilder cues = new StringBuilder();
        for (String c : m.cues) {
            if (cues.length() > 0) cues.append('\n');
            cues.append("•  ").append(c);
        }
        ((TextView) findViewById(R.id.arena_player_cues)).setText(cues);
        TextView safety = findViewById(R.id.arena_player_safety);
        String safetyText = routine.safety(level);
        safety.setVisibility(safetyText.isEmpty() ? View.GONE : View.VISIBLE);
        safety.setText(getString(R.string.arena_safety_line, safetyText));

        Button back = findViewById(R.id.arena_player_back);
        back.setEnabled(index > 0);
        back.setAlpha(index > 0 ? 1f : 0.4f);
        Button next = findViewById(R.id.arena_player_next);
        boolean last = index == total - 1;
        next.setText(!last ? R.string.arena_routine_next
                : canCheckIn ? R.string.arena_routine_finish_checkin : R.string.arena_routine_finish);
        renderTimer();
    }

    // ---- Hold timer ----------------------------------------------------------------

    private void resetTimer() {
        pause();
        phases = ArenaHoldPlan.phases(moves.get(index).dose);
        phase = 0;
        finished = false;
        remainingMs = phases.isEmpty() ? 0 : phases.get(0).seconds * 1000L;
    }

    private void onToggle() {
        if (phases.isEmpty()) return;
        if (finished) {
            resetTimer();
            start();
        } else if (running) {
            pause();
        } else {
            start();
        }
        renderTimer();
    }

    private void start() {
        running = true;
        endAt = SystemClock.elapsedRealtime() + remainingMs;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ticker.removeCallbacks(tick);
        ticker.post(tick);
    }

    private void pause() {
        if (running) remainingMs = Math.max(0, endAt - SystemClock.elapsedRealtime());
        running = false;
        ticker.removeCallbacks(tick);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void onTick() {
        if (!running) return;
        long rem = endAt - SystemClock.elapsedRealtime();
        if (rem <= 0) {
            advance(true);
            return;
        }
        ((TextView) findViewById(R.id.arena_timer_clock)).setText(ArenaHoldPlan.clock(rem));
        ticker.postDelayed(tick, Math.min(TICK_MS, rem));
    }

    /** Next phase; {@code timedOut} = the clock ran out (cue the user), else a manual skip. */
    private void advance(boolean timedOut) {
        if (timedOut) cue();
        phase++;
        if (phase >= phases.size()) {
            phase = phases.size() - 1;
            finished = true;
            pause();
            remainingMs = 0;
        } else {
            remainingMs = phases.get(phase).seconds * 1000L;
            if (running) {
                // keep counting straight into the next phase, measured from the planned end
                endAt = (timedOut ? endAt : SystemClock.elapsedRealtime()) + remainingMs;
                ticker.removeCallbacks(tick);
                ticker.post(tick);
            }
        }
        renderTimer();   // arena_timer_phase is a live region, so the new phase is announced
    }

    private void cue() {
        View box = findViewById(R.id.arena_timer);
        box.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 200);
        } catch (RuntimeException ignored) {
            // no audio available: the vibration and the screen still show it
        }
    }

    private void renderTimer() {
        View box = findViewById(R.id.arena_timer);
        if (box == null) return;
        if (phases.isEmpty()) {
            box.setVisibility(View.GONE);
            return;
        }
        box.setVisibility(View.VISIBLE);
        ArenaHoldPlan.Phase p = phases.get(phase);
        String label;
        if (finished) {
            label = getString(R.string.arena_hold_done);
        } else if (p.kind == ArenaHoldPlan.REST) {
            label = getString(R.string.arena_hold_phase_rest);
        } else if (p.kind == ArenaHoldPlan.SWITCH) {
            label = getString(R.string.arena_hold_phase_switch);
        } else {
            int sets = phases.get(phases.size() - 1).set;
            label = getString(R.string.arena_hold_phase_hold);
            if (sets > 1) label += " · " + getString(R.string.arena_hold_set, p.set, sets);
            if (p.side == 1) label += " · " + getString(R.string.arena_hold_side_first);
            else if (p.side == 2) label += " · " + getString(R.string.arena_hold_side_second);
        }
        ((TextView) findViewById(R.id.arena_timer_phase)).setText(label);
        long rem = running ? Math.max(0, endAt - SystemClock.elapsedRealtime()) : remainingMs;
        ((TextView) findViewById(R.id.arena_timer_clock)).setText(finished ? "✓" : ArenaHoldPlan.clock(rem));

        Button toggle = findViewById(R.id.arena_timer_toggle);
        boolean fresh = phase == 0 && remainingMs == p.seconds * 1000L;
        toggle.setText(finished ? R.string.arena_hold_restart
                : running ? R.string.arena_hold_pause
                : fresh ? R.string.arena_hold_start : R.string.arena_hold_resume);
        Button skip = findViewById(R.id.arena_timer_skip);
        skip.setEnabled(!finished);
        skip.setAlpha(finished ? 0.4f : 1f);
    }

    @Override
    protected void onDestroy() {
        ticker.removeCallbacks(tick);
        if (tone != null) tone.release();
        ArenaMoveArt.stop(findViewById(R.id.arena_player_art));
        super.onDestroy();
    }
}
