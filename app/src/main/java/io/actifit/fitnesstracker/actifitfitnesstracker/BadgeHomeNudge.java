package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import com.android.volley.RequestQueue;

/**
 * The dashboard's "Badges to claim" card. Shown only when the logged-in user has at least one
 * badge ready to claim; "Claim now" opens their profile's badges, where the claim buttons are.
 *
 * The count is the bot's (GET /badgeClaimable, the same one web and iOS show); the app applies
 * no badge rules for it. Until that endpoint is live (bot 0.3.20), an HTTP or network error
 * falls back to the count the app used before. A result is cached for a few minutes so
 * returning to the dashboard doesn't refetch every time, and dropped after any claim.
 */
public final class BadgeHomeNudge {

    private BadgeHomeNudge() {}

    private static final long CACHE_MS = 5 * 60 * 1000L;

    private static String cachedUser;
    private static int cachedCount;
    private static String cachedFirstName;
    private static long loadedAtMs;
    // Bumped per load and on invalidate; a load started earlier must not publish its result.
    private static int generation;
    // One app-lifetime queue: the dashboard resumes often, and a queue per resume leaks threads.
    private static RequestQueue queue;

    /** Call after a claim, so the dashboard recounts on its next resume. */
    public static void invalidate() {
        // expire, but keep showing the last count until the recount lands (no flicker)
        loadedAtMs = 0;
        generation++;
    }

    public static void refresh(Activity act, String me) {
        View card = act.findViewById(R.id.badges_home_card);
        if (card == null) return;
        String user = me == null ? "" : me;
        if (user.isEmpty()) {
            cachedUser = null;
            generation++;   // a load for the user who just logged out must not show
            card.setVisibility(View.GONE);
            return;
        }
        long now = System.currentTimeMillis();
        if (user.equals(cachedUser) && now - loadedAtMs < CACHE_MS) {
            bind(act, cachedCount, cachedFirstName);
            return;
        }
        if (!user.equals(cachedUser)) card.setVisibility(View.GONE);
        if (queue == null) queue = ActifitQueue.scoped(act.getApplicationContext());
        final int gen = ++generation;
        BadgesApi.loadClaimable(act, queue, user, c -> {
            if (gen != generation) return;
            if (c == null) {
                loadFallback(act, user, gen);
                return;
            }
            String first = c.names.isEmpty() ? "" : c.names.get(0);
            publish(act, user, gen, c.count, first, true);
        });
    }

    /** Before bot 0.3.20: the profile badges and the server-checked ones, counted as before. */
    private static void loadFallback(Activity act, String user, int gen) {
        final BadgesApi.Snapshot[] legacy = {null};
        final int[] wave = {-1}; // -1: unknown
        final int[] pending = {2};
        Runnable done = () -> {
            if (--pending[0] > 0) return;
            // Without the held list a profile badge counted claimable may already be claimed,
            // so only the server-checked count is used then. A partial count isn't cached.
            boolean legacyOk = legacy[0].claimed != null;
            int count = (legacyOk ? BadgeLogic.claimable(legacy[0].claimed, legacy[0].eligibility).size() : 0)
                    + Math.max(0, wave[0]);
            publish(act, user, gen, count, "", legacyOk && wave[0] >= 0);
        };
        BadgesApi.loadWave(act, queue, user, (cat, prog) -> {
            if (prog != null) wave[0] = prog.claimableCount();
            done.run();
        });
        BadgesApi.load(act, queue, user, true, snap -> {
            legacy[0] = snap;
            done.run();
        });
    }

    private static void publish(Activity act, String user, int gen, int count, String firstName, boolean cache) {
        if (gen != generation) return;
        if (cache) {
            cachedUser = user;
            cachedCount = count;
            cachedFirstName = firstName;
            loadedAtMs = System.currentTimeMillis();
        }
        if (act.isFinishing() || act.isDestroyed()) return;
        bind(act, count, firstName);
    }

    private static void bind(Activity act, int count, String firstName) {
        View card = act.findViewById(R.id.badges_home_card);
        if (card == null) return;
        if (count <= 0) {
            card.setVisibility(View.GONE);
            return;
        }
        TextView title = act.findViewById(R.id.badges_home_card_title);
        TextView text = act.findViewById(R.id.badges_home_card_text);
        TextView including = act.findViewById(R.id.badges_home_card_including);
        Button claim = act.findViewById(R.id.badges_home_card_claim);
        String body = count == 1 ? act.getString(R.string.badges_card_one)
                : act.getResources().getQuantityString(R.plurals.badges_card_many, count, count);
        text.setText(body);
        // Badge names come from the bot in English only: name one only in an English UI.
        String lang = act.getResources().getConfiguration().getLocales().get(0).getLanguage();
        String inc = firstName != null && !firstName.isEmpty() && "en".equals(lang)
                ? act.getString(R.string.badges_card_including, firstName) : "";
        including.setText(inc);
        including.setVisibility(inc.isEmpty() ? View.GONE : View.VISIBLE);
        // One item for a screen reader: title, count and the named badge together.
        View content = act.findViewById(R.id.badges_home_card_content);
        content.setContentDescription(title.getText() + ". " + body + (inc.isEmpty() ? "" : " " + inc));
        claim.setOnClickListener(v -> act.startActivity(ProfileActivity.badgesIntent(act)));
        card.setVisibility(View.VISIBLE);
    }
}
