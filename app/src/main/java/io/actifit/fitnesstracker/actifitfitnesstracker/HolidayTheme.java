package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.function.Consumer;

/**
 * Holiday look (Mobile 1 #78): the snow frame shows while the user has an active seasonal
 * gadget, i.e. one whose product is marked {@code specialevent} with an {@code event} name.
 * It is decoration only; rewards are decided by the bot.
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

    private static boolean isSeasonal(JSONObject product) {
        return product.optBoolean("specialevent", false)
                && !product.optString("event", "").trim().isEmpty();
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
                base + app.getString(R.string.active_gadgets_url) + user, null,
                r -> done.accept(isFestive(r.optJSONArray("own"), productsCache)),
                e -> done.accept(false)));
        if (productsCache != null) { loadActive.run(); return; }
        queue.add(new JsonArrayRequest(Request.Method.GET,
                base + app.getString(R.string.products_link), null,
                list -> { rememberProducts(list); loadActive.run(); },
                e -> done.accept(false)));
    }
}
