package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Guided routine player (Trello #189, design "Mobile 2"). One move per screen with Back /
 * Next. Purely client-side: stepping through moves records nothing. On the last move the
 * primary button hands off to the check-in by finishing with {@link #EXTRA_CHECKIN} set,
 * but only when the caller says a check-in is possible today ({@link #EXTRA_CAN_CHECKIN}).
 */
public class ArenaRoutinePlayerActivity extends BaseActivity {

    public static final String EXTRA_METRIC = "metric";
    public static final String EXTRA_START = "start";
    public static final String EXTRA_CAN_CHECKIN = "can_checkin";
    /** Result extra: the user tapped "Finish & mark today done". */
    public static final String EXTRA_CHECKIN = "checkin";

    private static final String STATE_INDEX = "index";

    private ArenaRoutine routine;
    private int index;
    private boolean canCheckIn;

    public static Intent intent(Context ctx, String metric, int start, boolean canCheckIn) {
        return new Intent(ctx, ArenaRoutinePlayerActivity.class)
                .putExtra(EXTRA_METRIC, metric)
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        routine = ArenaRoutine.forMetric(getIntent().getStringExtra(EXTRA_METRIC));
        if (routine == null || routine.moves.isEmpty()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_arena_routine_player);
        canCheckIn = getIntent().getBooleanExtra(EXTRA_CAN_CHECKIN, false);
        int start = savedInstanceState != null ? savedInstanceState.getInt(STATE_INDEX)
                : getIntent().getIntExtra(EXTRA_START, 0);
        index = Math.max(0, Math.min(start, routine.moves.size() - 1));

        findViewById(R.id.arena_player_close).setOnClickListener(v -> finish());
        findViewById(R.id.arena_player_back).setOnClickListener(v -> {
            if (index > 0) {
                index--;
                render();
            }
        });
        findViewById(R.id.arena_player_next).setOnClickListener(v -> {
            if (index < routine.moves.size() - 1) {
                index++;
                render();
            } else if (canCheckIn) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_CHECKIN, true));
                finish();
            } else {
                finish();
            }
        });
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_INDEX, index);
    }

    private void render() {
        ArenaRoutine.Move m = routine.moves.get(index);
        int total = routine.moves.size();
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

        ArenaMoveArt.show(findViewById(R.id.arena_player_art), m.key);
        ((TextView) findViewById(R.id.arena_player_focus)).setText(m.focus);
        ((TextView) findViewById(R.id.arena_player_name)).setText(m.name);
        ((TextView) findViewById(R.id.arena_player_reps)).setText(m.reps);
        StringBuilder cues = new StringBuilder();
        for (String c : m.cues) {
            if (cues.length() > 0) cues.append('\n');
            cues.append("•  ").append(c);
        }
        ((TextView) findViewById(R.id.arena_player_cues)).setText(cues);
        ((TextView) findViewById(R.id.arena_player_safety)).setText(getString(R.string.arena_safety_line, routine.safety));

        Button back = findViewById(R.id.arena_player_back);
        back.setEnabled(index > 0);
        back.setAlpha(index > 0 ? 1f : 0.4f);
        Button next = findViewById(R.id.arena_player_next);
        boolean last = index == total - 1;
        next.setText(!last ? R.string.arena_routine_next
                : canCheckIn ? R.string.arena_routine_finish_checkin : R.string.arena_routine_finish);
    }

    @Override
    protected void onDestroy() {
        ArenaMoveArt.stop(findViewById(R.id.arena_player_art));
        super.onDestroy();
    }
}
