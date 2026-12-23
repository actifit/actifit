package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.function.Consumer;

/**
 * Holiday look (Mobile 1 #78, iOS parity): snow shows while the user has an active seasonal
 * gadget, i.e. one whose product is marked {@code specialevent} with an {@code event} name, or the
 * Snow Globe. The Snow Globe follows the bot's active cosmetics instead ({@code /activeCosmetics}),
 * matched on the cosmetic id, never on a gadget name. All of it is decoration only.
 */
final class HolidayTheme {

    private HolidayTheme() {}

    /** Catalogue cached per process; it changes rarely and every screen would refetch it. */
    private static JSONArray productsCache;

    /** True when any gadget in {@code active} (activeGadgetsByUserApp "own") is a seasonal product. */
    static boolean isFestive(JSONArray active, JSONArray products) {
        if (active == null || products == null) return false;
        for (int i = 0; i < active.length(); i++) {
            JSONObject g = active.optJSONObject(i);
            if (g == null) continue;
            JSONObject p = findProduct(products, g.optString("gadget"));
            if (p != null && isSeasonal(p)) return true;
        }
        return false;
    }

    /** Any season (holiday_2026, winter_2026, ...): never keyed on one event id. */
    private static boolean isSeasonal(JSONObject product) {
        return product.optBoolean("specialevent", false)
                && !(product.optString("event", "") + product.optString("event_id", "")).trim().isEmpty();
    }

    private static JSONObject findProduct(JSONArray products, String id) {
        if (id == null || id.isEmpty()) return null;
        for (int i = 0; i < products.length(); i++) {
            JSONObject p = products.optJSONObject(i);
            if (p != null && id.equals(p.optString("_id"))) return p;
        }
        return null;
    }

    /** Remember a catalogue another screen already loaded, so {@link #check} skips the fetch. */
    static void rememberProducts(JSONArray products) {
        if (products != null && products.length() > 0) productsCache = products;
    }

    /** Fetch {@code user}'s active gadgets (and the catalogue if not cached); answers false on any error. */
    static void check(Context ctx, RequestQueue queue, String user, Consumer<Boolean> done) {
        if (user == null || user.isEmpty()) { done.accept(false); return; }
        Context app = ctx.getApplicationContext();
        String base = Utils.apiUrl(app);
        Runnable loadActive = () -> queue.add(new JsonObjectRequest(Request.Method.GET,
                base + app.getString(R.string.active_gadgets_url) + android.net.Uri.encode(user), null,
                r -> done.accept(isFestive(r.optJSONArray("own"), productsCache)),
                e -> done.accept(false)));
        if (productsCache != null) { loadActive.run(); return; }
        queue.add(new JsonArrayRequest(Request.Method.GET,
                base + app.getString(R.string.products_link), null,
                list -> { rememberProducts(list); loadActive.run(); },
                e -> done.accept(false)));
    }

    static final String SNOW_GLOBE = "snow_globe";

    /** What a holiday screen shows (iOS ProfileViewController: hasHolidayGadget = seasonal || globe). */
    static final class Look {
        final boolean snow, frame, globe;

        Look(boolean snow, boolean frame, boolean globe) {
            this.snow = snow;
            this.frame = frame;
            this.globe = globe;
        }
    }

    /** Snow for either; the Snow Globe draws the globe and replaces the seasonal frame. */
    static Look look(boolean seasonalGadget, boolean snowGlobe) {
        return new Look(seasonalGadget || snowGlobe, seasonalGadget && !snowGlobe, snowGlobe);
    }

    /** True when {@code list} (/activeCosmetics reply) holds {@code id} and its {@code until} is still ahead. */
    static boolean hasCosmetic(JSONArray list, String id, long nowMs) {
        if (list == null) return false;
        for (int i = 0; i < list.length(); i++) {
            JSONObject c = list.optJSONObject(i);
            if (c == null || !id.equals(c.optString("id"))) continue;
            String until = c.optString("until", "");
            Long end = until.isEmpty() ? null : SaleWindow.parseMs(until);
            if (end != null && nowMs < end) return true;
        }
        return false;
    }

    /** Ask the bot whether {@code user} has the cosmetic {@code id} active; false on any error. */
    static void checkCosmetic(Context ctx, RequestQueue queue, String user, String id, Consumer<Boolean> done) {
        if (user == null || user.isEmpty()) { done.accept(false); return; }
        Context app = ctx.getApplicationContext();
        queue.add(new StringRequest(Request.Method.GET, Utils.apiUrl(app) + "activeCosmetics/" + android.net.Uri.encode(user),
                body -> {
                    boolean on = false;
                    try { on = hasCosmetic(new JSONArray(body), id, System.currentTimeMillis()); }
                    catch (Exception ignored) { }
                    done.accept(on);
                },
                e -> done.accept(false)));
    }
}
