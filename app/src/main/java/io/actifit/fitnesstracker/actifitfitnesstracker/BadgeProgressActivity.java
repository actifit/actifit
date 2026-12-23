package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.SharedPreferences;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.android.volley.RequestQueue;
import com.bumptech.glide.Glide;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Progress toward the server-checked badges (badges wave 1) for the logged-in user, with a Claim
 * button on every badge the bot says is claimable. Reached from the own profile.
 *
 * The bot owns the rules: this screen shows /badgeProgress and claims through
 * {@link BadgesApi#claim}, which re-checks on the server, records the claim on chain and joins a
 * claim already in flight from another screen.
 */
public class BadgeProgressActivity extends BaseActivity {

    private RequestQueue queue;
    private String user;
    private BadgeWave.Catalog catalog;
    private BadgeWave.Progress progress;
    private int loadGeneration;
    // claims this screen already waits on (a redraw must not subscribe twice)
    private final java.util.Set<String> awaiting = new java.util.HashSet<>();

    private View scroll, loading, error;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_badge_progress);
        SharedPreferences prefs = getSharedPreferences("actifitSets", MODE_PRIVATE);
        user = prefs.getString("actifitUser", "");
        scroll = findViewById(R.id.badge_progress_scroll);
        loading = findViewById(R.id.badge_progress_loading);
        error = findViewById(R.id.badge_progress_error);
        list = findViewById(R.id.badge_progress_list);
        View back = findViewById(R.id.badge_progress_back);
        back.setOnClickListener(v -> finish());
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) back.setScaleX(-1f);
        error.setOnClickListener(v -> load());
        queue = ActifitQueue.scoped(this);
        if (user.isEmpty()) {
            finish();
            return;
        }
        load();
    }

    @Override
    protected void onDestroy() {
        if (queue != null) queue.cancelAll(r -> true);
        super.onDestroy();
    }

    /**
     * Catalog and progress; the error view (tap to retry) if either fails on the first load. A
     * failed reload keeps the cards on screen. {@code then} runs after a successful load.
     */
    private void load() {
        load(null);
    }

    private void load(Runnable then) {
        final int gen = ++loadGeneration;
        if (progress == null) {
            loading.setVisibility(View.VISIBLE);
            error.setVisibility(View.GONE);
        }
        BadgesApi.loadWave(this, queue, user, (cat, prog) -> {
            if (gen != loadGeneration || isFinishing() || isDestroyed()) return;
            loading.setVisibility(View.GONE);
            if (cat == null || prog == null) {
                if (progress != null) {
                    Toast.makeText(this, R.string.badges_load_error, Toast.LENGTH_SHORT).show();
                    render(); // clear the spinner of a claim that ended
                    return;
                }
                scroll.setVisibility(View.GONE);
                error.setVisibility(View.VISIBLE);
                return;
            }
            catalog = cat;
            progress = prog;
            error.setVisibility(View.GONE);
            scroll.setVisibility(View.VISIBLE);
            render();
            if (then != null) then.run();
        });
    }

    private void render() {
        list.removeAllViews();
        long now = System.currentTimeMillis();
        for (BadgeWave.Limited l : catalog.limited) {
            BadgeWave.LimitedProgress lp = progress.limited.get(l.id);
            if (lp != null && BadgeWave.showLimited(l, now)) list.addView(limitedCard(l, lp));
        }
        for (BadgeWave.Family f : catalog.families) {
            BadgeWave.FamilyProgress fp = progress.families.get(f.id);
            if (fp != null) list.addView(familyCard(f, fp));
        }
    }

    private View familyCard(BadgeWave.Family f, BadgeWave.FamilyProgress fp) {
        View card = getLayoutInflater().inflate(R.layout.item_badge_progress, list, false);
        BadgeWave.Next next = fp.next;
        int shownLevel = next != null ? next.level : f.tiers.size();
        BadgeWave.Tier shown = f.tier(shownLevel);
        String name = f.tiers.size() > 1 ? f.name + " " + BadgeWave.roman(shownLevel) : f.name;
        bindHeader(card, name, f.id, f.desc, shown == null ? null : shown.art, next == null || next.claimable);

        TextView value = card.findViewById(R.id.badge_card_value);
        ProgressBar bar = card.findViewById(R.id.badge_card_bar);
        if (next == null) {
            bar.setVisibility(View.GONE);
            value.setText(R.string.badges_all_tiers);
        } else {
            bar.setProgress(Math.round(BadgeWave.fraction(fp.value, next.target) * 1000));
            value.setText(valueText(fp.value, next.target, f.id, f.unit));
        }

        int readyCount = BadgeWave.readyLevels(f, fp);
        TextView readyLine = card.findViewById(R.id.badge_card_ready);
        if (readyCount > 1) {
            // the dashboard counts every one of these; the card shows only the lowest
            readyLine.setText(getResources().getQuantityString(R.plurals.badges_levels_ready, readyCount, readyCount));
            readyLine.setVisibility(View.VISIBLE);
        }

        LinearLayout row = card.findViewById(R.id.badge_card_tiers);
        int size = Math.round(28 * getResources().getDisplayMetrics().density);
        int gap = Math.round(4 * getResources().getDisplayMetrics().density);
        for (BadgeWave.Tier t : f.tiers) {
            ImageView thumb = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(gap);
            thumb.setLayoutParams(lp);
            boolean held = t.level <= fp.claimedLevel;
            boolean ready = t.level > fp.claimedLevel && t.level <= fp.claimedLevel + readyCount;
            loadArt(thumb, t.art, held);
            thumb.setContentDescription(getString(R.string.badge_tile_description,
                    f.name + " " + BadgeWave.roman(t.level), getString(held ? R.string.badge_state_claimed
                            : ready ? R.string.badge_state_claimable : R.string.badge_state_locked)));
            row.addView(thumb);
        }

        if (next != null && next.claimable) bindClaim(card, next.badge, name);
        return card;
    }

    private View limitedCard(BadgeWave.Limited l, BadgeWave.LimitedProgress lp) {
        View card = getLayoutInflater().inflate(R.layout.item_badge_progress, list, false);
        card.findViewById(R.id.badge_card_tag).setVisibility(View.VISIBLE);
        bindHeader(card, l.name, l.id, l.desc, l.art, lp.claimed || lp.claimable);
        ProgressBar bar = card.findViewById(R.id.badge_card_bar);
        bar.setProgress(Math.round(BadgeWave.fraction(lp.value, lp.target) * 1000));
        String when = lp.open
                ? getString(R.string.badges_limited_ends, BadgeWave.utcDay(l.untilMs, Locale.getDefault()))
                : getString(R.string.badges_limited_claim_by, BadgeWave.utcDay(l.claimUntilMs, Locale.getDefault()));
        TextView value = card.findViewById(R.id.badge_card_value);
        if (l.purchased) {
            // bought with its gadget: no progress to show, only the dates
            bar.setVisibility(View.GONE);
            value.setText(when);
        } else {
            value.setText(valueText(lp.value, lp.target, l.id, l.unit) + "  ·  " + when);
        }
        card.findViewById(R.id.badge_card_tiers).setVisibility(View.GONE);
        if (lp.claimed) {
            TextView status = card.findViewById(R.id.badge_card_status);
            status.setText("✓ " + getString(R.string.badges_claimed));
            status.setTextColor(getColor(R.color.md_theme_success));
            status.setVisibility(View.VISIBLE);
        } else if (lp.claimable && !l.purchased) {
            bindClaim(card, l.badge, l.name);
        }
        return card;
    }

    private void bindHeader(View card, String name, String id, String catalogDesc, String art, boolean inColour) {
        ((TextView) card.findViewById(R.id.badge_card_name)).setText(name);
        int descRes = BadgeWave.descRes(id);
        ((TextView) card.findViewById(R.id.badge_card_desc)).setText(descRes != 0 ? getString(descRes) : catalogDesc);
        loadArt(card.findViewById(R.id.badge_card_art), art, inColour);
    }

    private String valueText(long value, long target, String id, String catalogUnit) {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.getDefault());
        int unitRes = BadgeWave.unitRes(id);
        return getString(R.string.badges_progress_value, nf.format(Math.min(value, target)), nf.format(target),
                unitRes != 0 ? getString(unitRes) : catalogUnit);
    }

    private void loadArt(ImageView view, String path, boolean inColour) {
        String url = BadgeWave.artUrl(path);
        Glide.with(this).load(url).placeholder(R.drawable.badge_placeholder).error(R.drawable.badge_placeholder).into(view);
        if (!inColour) {
            ColorMatrix gray = new ColorMatrix();
            gray.setSaturation(0f);
            view.setColorFilter(new ColorMatrixColorFilter(gray));
            view.setAlpha(0.4f);
        }
    }

    private void bindClaim(View card, String badge, String name) {
        Button claim = card.findViewById(R.id.badge_card_claim);
        View spinner = card.findViewById(R.id.badge_card_claiming);
        boolean thisOne = BadgesApi.isClaiming(badge);
        claim.setVisibility(thisOne ? View.INVISIBLE : View.VISIBLE);
        claim.setEnabled(!BadgesApi.isAnyClaiming());
        spinner.setVisibility(thisOne ? View.VISIBLE : View.GONE);
        claim.setOnClickListener(v -> claim(badge, name));
        claim.setContentDescription(getString(R.string.badge_tile_description, getString(R.string.badges_claim), name));
        // a claim started on another screen: wait for its reply here too
        if (thisOne) await(badge, name);
    }

    private void claim(String badge, String name) {
        await(badge, name);
        render(); // show the spinner and disable the other buttons
    }

    /** Starts the claim, or joins the one in flight; at most one subscription per badge. */
    private void await(String badge, String name) {
        if (!awaiting.add(badge)) return;
        BadgesApi.claim(this, user, badge, (BadgesApi.ClaimResultCallback) (r, reason) -> {
            awaiting.remove(badge);
            onClaimed(r, reason, badge, name);
        });
    }

    private void onClaimed(BadgeLogic.ClaimReply reply, String reason, String badge, String name) {
        if (isFinishing() || isDestroyed()) return;
        switch (reply) {
            case SUCCESS:
                Toast.makeText(this, getString(R.string.badges_claim_ok, name), Toast.LENGTH_LONG).show();
                break;
            case NOT_ELIGIBLE:
                Toast.makeText(this, BadgeWave.reasonMessage(reason), Toast.LENGTH_LONG).show();
                break;
            case AUTH:
                Toast.makeText(this, R.string.badges_login_again, Toast.LENGTH_LONG).show();
                break;
            default:
                // the claim may have been stored before the reply was lost: ask the server first
                load(() -> {
                    if (!BadgeWave.isHeld(progress, badge)) {
                        Toast.makeText(this, R.string.badges_err_generic, Toast.LENGTH_LONG).show();
                    }
                });
                return;
        }
        load(); // the server's view after the claim
    }
}
