package io.actifit.fitnesstracker.actifitfitnesstracker;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class SingleProductModel implements Comparable<SingleProductModel>{

    public String id;
    public String name;
    public boolean active;
    public String type;
    public JSONArray price;
    public int level;
    public String image;
    public String provider;
    public String description;
    public JSONObject benefits;
    public JSONArray boosts;
    public JSONArray requirements;
    public boolean allReqtsMet;
    public int count;
    public String validity;
    public int validityVal;
    public Double priceAFIT;
    public Double priceHIVE;
    public boolean isFriendRewarding = false;
    public String beneficiary = "";
    public int nonConsumedCopy;
    public int totalBought;
    public int totalConsumed;
    public int remainingBoosts;
    public boolean specialevent;
    public String event;
    // holiday contract (#78): sale window (ISO, UTC; start inclusive, end exclusive),
    // gift pair (buyer and friend both get a copy) and bundle contents (product ids)
    public String saleStart = "";
    public String saleEnd = "";
    public boolean giftPair;
    /** Buying it grants a limited badge (Yule Log); the badge id, or "" */
    public String grantsBadge = "";
    /** Most copies one user may buy (server max_per_user); 0 = no limit given */
    public int maxPerUser;
    public JSONArray bundleItems = new JSONArray();
    public String bundleNames = "";
    public boolean onSale = true;
    /** Granted as a reward (Sleigh Bell, Spotlight Star): never sold, so never a buy button; shown only when held. */
    public boolean rewardOnly;
    /** Not-yet-consumed copies (active or not) the user bought themselves; gift copies not counted. */
    public int ownCopies;
    /** Copies waiting to be activated: bought by the user vs. received as a gift. */
    public int ownUnusedCopies;
    public int giftUnusedCopies;
    /** Copies counted against max_per_user, any status, all but gifts (as the bot counts); -1 = unknown. */
    public int limitCopies = -1;
    /** The catalogue gave a stock count (a missing one is not "sold out", as on the website). */
    public boolean hasCount;
    /** The server's buy check for an Arena Challenge requirement: null = not asked or no answer. */
    public Boolean serverBuyable;

    /** Recounts copies from the user's non-consumed gadget list, then applies the gift rule. */
    void recountCopies(JSONArray nonConsumed) {
        ownCopies = 0;
        ownUnusedCopies = 0;
        giftUnusedCopies = 0;
        for (int i = 0; nonConsumed != null && i < nonConsumed.length(); i++) {
            JSONObject e = nonConsumed.optJSONObject(i);
            if (e == null || !id.equals(e.optString("gadget"))) continue;
            // reward copies (Sleigh Bell, Spotlight Star) count like gifts: not bought, never given on
            boolean gift = "gift".equals(e.optString("source")) || "reward".equals(e.optString("source"));
            if (!gift) ownCopies++; // the lost-reply HIVE settle compares against this
            if ("active".equals(e.optString("status"))) continue;
            if (gift) giftUnusedCopies++; else ownUnusedCopies++;
        }
        applyGiftRule();
    }

    /**
     * A bought Frosty Friend copy always needs a friend; a received gift copy activates alone
     * (it is already the friend's half and can't be given on). With a friend the server uses an
     * own copy, without one a gift copy, so the friend is asked for unless only gift copies wait.
     */
    void applyGiftRule() {
        if (giftPair) isFriendRewarding = !(giftUnusedCopies > 0 && ownUnusedCopies == 0);
    }

    /** "Name L1, Name L2" for the bundle's product ids, read from the full catalogue. */
    static String bundleNames(JSONArray ids, JSONArray catalogue) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            for (int j = 0; j < catalogue.length(); j++) {
                JSONObject p = catalogue.optJSONObject(j);
                if (p == null || !id.equals(p.optString("_id"))) continue;
                if (out.length() > 0) out.append(", ");
                out.append(p.optString("name"));
                if (p.optInt("level", 0) > 0) out.append(" L").append(p.optInt("level"));
                break;
            }
        }
        return out.toString();
    }

    /**
     * Copies that count against max_per_user: every copy in any status but a gift, so reward
     * copies count, as the bot's purchase check (source != 'gift'). -1 when a list is missing.
     */
    static int limitCopies(String id, JSONArray nonConsumed, JSONArray consumed) {
        if (nonConsumed == null || consumed == null) return -1;
        int n = 0;
        for (JSONArray list : new JSONArray[]{nonConsumed, consumed}) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject e = list.optJSONObject(i);
                if (e != null && id.equals(e.optString("gadget")) && !"gift".equals(e.optString("source"))) n++;
            }
        }
        return n;
    }

    /** It has an Arena Challenge requirement, which only the server's buy check can answer. */
    boolean needsServerCheck() {
        for (int i = 0; requirements != null && i < requirements.length(); i++) {
            if (isServerChecked(requirements.optJSONObject(i))) return true;
        }
        return false;
    }

    /** A productBuyCheck reply: ok → TRUE; "requirements_unavailable" (the server couldn't check) or no verdict → null; any other no → FALSE. */
    static Boolean buyCheckAnswer(JSONObject verdict) {
        if (!verdict.has("ok")) return null; // not a verdict
        if (verdict.optBoolean("ok", false)) return Boolean.TRUE;
        return "requirements_unavailable".equals(verdict.optString("reason")) ? null : Boolean.FALSE;
    }

    /** Buyable as far as the app can tell: on sale, in stock, below the limit, requirements met. */
    boolean buyableHere() {
        return !rewardOnly && onSale && !(hasCount && count <= 0) && allReqtsMet
                && !(maxPerUser > 0 && limitCopies >= maxPerUser);
    }

    /**
     * The "Available to me" filter: a copy the user can switch on or off, or one they can buy
     * now (the website's isProductBuyable). A low AFIT balance doesn't hide it; an AFIT
     * requirement does. An Arena requirement hides it only once the server has said no.
     */
    boolean availableToMe() {
        if (nonConsumedCopy != NOCOPY) return true;
        return buyableHere() && !Boolean.FALSE.equals(serverBuyable);
    }

    /** Requirement item the app cannot count: the server checks it on buy (#78 Hold Strong Belt). */
    static final String ARENA_CHALLENGE = "Arena Challenge";

    static boolean isServerChecked(JSONObject req) {
        // the bot and the website compare trimmed and case-blind
        return req != null && ARENA_CHALLENGE.equalsIgnoreCase(req.optString("item").trim());
    }

    /** An AFIT-holding requirement: {item:"AFIT", count} as the bot and website read it (or an old AFIT key). */
    static boolean isAfitReqt(JSONObject req) {
        return req != null && (req.has("AFIT") || "AFIT".equalsIgnoreCase(req.optString("item").trim()));
    }

    /**
     * One boost line from the {@code boost_match_note} template, as on iOS (GadgetDisplay.boost).
     * Only the known boost types add text ("percent_reward" and "percent" become "%"), so a new
     * type the bot adds (phase 2-3 holiday boosts) never shows as raw text.
     */
    static String boostLine(String template, String amount, String type, String unit, String recipient) {
        String value = amount == null || "null".equals(amount.trim()) ? "" : amount.trim();
        // the line goes through Html.fromHtml: a unit from the bot is text, never markup
        String what = unit == null || "null".equals(unit.trim()) ? ""
                : unit.trim().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        String figure = value.isEmpty() ? ""
                : "percent_reward".equals(type) || "percent".equals(type) ? value + " %" : value;
        String line = (figure.isEmpty() ? template.replace("+ _AMOUNT_", "") : template)
                .replace("_AMOUNT_", figure).replace("_TYPE_", "")
                .replace("_UNIT_", what).replace("_RECIPIENT_", recipient);
        return line.trim().replaceAll(" {2,}", " ");
    }

    /** A boost's figure: boost_amount, else boost_min_amount (as iOS), with JSON null as missing. */
    static String boostAmount(JSONObject boost) {
        String a = boost.isNull("boost_amount") ? "" : boost.optString("boost_amount");
        return a.trim().isEmpty() && !boost.isNull("boost_min_amount") ? boost.optString("boost_min_amount") : a;
    }

    /** Text for a boost's boost_condition; 0 for one this app doesn't know (the line then shows without it). */
    static int conditionRes(String condition) {
        return "arena_checkin_day".equals(condition) ? R.string.gadget_boost_arena_checkin_day : 0;
    }

    /** "<line>, <condition>" as on iOS, or the line alone when there is no condition text. */
    static String withCondition(String line, String condition) {
        return condition == null || condition.isEmpty() ? line : line + ", " + condition;
    }

    /** On sale now: inside its window, and never for a reward-only item (no buy, no "Limited, until", no sale snow). */
    static boolean onSale(boolean rewardOnly, boolean specialevent, String start, String end, long nowMs) {
        return !rewardOnly && SaleWindow.isOpen(specialevent, start, end, nowMs);
    }

    static boolean isFriendBoost(JSONObject boost) {
        return "friend".equals(boost.optString("boost_beneficiary"));
    }

    /** Image fields are either a file under the gadgets folder or a full URL (holiday_2026 icons). */
    static String imageUrl(String base, String image) {
        if (image == null) return base;
        return image.startsWith("http://") || image.startsWith("https://") ? image : base + image;
    }

    /** Market sort orders (the chip row); SORT_SEASONAL is the default. */
    static final int SORT_SEASONAL = 0, SORT_PRICE_LOW = 1, SORT_PRICE_HIGH = 2, SORT_NAME = 3;

    static java.util.Comparator<SingleProductModel> sortBy(int mode) {
        java.util.Comparator<SingleProductModel> byLevel = (a, b) -> a.level - b.level;
        java.util.Comparator<SingleProductModel> byName =
                (a, b) -> String.valueOf(a.name).compareToIgnoreCase(String.valueOf(b.name));
        java.util.Comparator<SingleProductModel> byPrice = (a, b) -> Double.compare(
                a.priceAFIT == null ? 0 : a.priceAFIT, b.priceAFIT == null ? 0 : b.priceAFIT);
        switch (mode) {
            case SORT_PRICE_LOW: return byPrice.thenComparing(byLevel);
            case SORT_PRICE_HIGH: return byPrice.reversed().thenComparing(byLevel);
            case SORT_NAME: return byName.thenComparing(byLevel);
            default:
                // gadgets on a seasonal sale first, then the usual order (by level)
                java.util.Comparator<SingleProductModel> seasonal =
                        (a, b) -> Boolean.compare(b.specialevent && b.onSale, a.specialevent && a.onSale);
                return seasonal.thenComparing(byLevel).thenComparing(byName);
        }
    }

    public final static int NOCOPY = 0;
    public final static int BOUGHTCOPY = 1;
    public final static int ACTIVECOPY = 2;


    public SingleProductModel(JSONObject jsonObject, JSONObject afitPrice){
        // first, so a malformed later field can't leave a reward or seasonal item looking buyable
        this.rewardOnly = jsonObject.optBoolean("reward_only", false);
        this.specialevent = jsonObject.optBoolean("specialevent", false);
        try {
            this.id = jsonObject.has("_id") ? jsonObject.getString("_id"):"";
            this.name = jsonObject.has("name") ? jsonObject.getString("name"):"";
            this.type = jsonObject.has("type") ? jsonObject.getString("type"):"";
            this.image = jsonObject.has("image") ? jsonObject.getString("image"):"";
            this.provider = jsonObject.has("provider") ? jsonObject.getString("provider"):"";
            this.description = jsonObject.has("description") ? jsonObject.getString("description"):"";
            this.benefits = jsonObject.has("benefits") ? jsonObject.getJSONObject("benefits"): new JSONObject();

            this.price = jsonObject.has("price") ? jsonObject.getJSONArray("price"):new JSONArray();
            this.boosts = (this.benefits!=null && this.benefits.has("boosts")) ? this.benefits.getJSONArray("boosts"):new JSONArray();

            if (jsonObject.has("requirements")) {
                this.requirements = !jsonObject.getString("requirements").equals("") ?jsonObject.getJSONArray("requirements"):new JSONArray();
            }
            this.active = jsonObject.has("active") ? jsonObject.getBoolean("active"):false;


            this.hasCount = jsonObject.has("count") && !jsonObject.isNull("count");
            this.count = this.hasCount ? jsonObject.getInt("count"):0;
            this.level = jsonObject.has("level") ? jsonObject.getInt("level"):0;
            this.validity = (this.benefits!=null && this.benefits.has("time_span")) ? this.benefits.getString("time_span") + " " +this.benefits.getString("time_unit"):"";
            this.validityVal = (this.benefits!=null && this.benefits.has("time_span")) ? Integer.parseInt(this.benefits.getString("time_span")):0;

            this.priceAFIT = Double.parseDouble(this.grabPrice("AFIT", true));
            if (afitPrice != null && afitPrice.has("afitHiveLastPrice")) {
                this.priceHIVE = Double.parseDouble(String.format(java.util.Locale.US, "%.3f", this.priceAFIT * afitPrice.getDouble("afitHiveLastPrice")));
            }

            this.event = jsonObject.has("event") ? jsonObject.getString("event"):"";
            // JSON null means no date, as for the bot; Android's optString would return "null"
            this.saleStart = jsonObject.isNull("sale_start") ? "" : jsonObject.optString("sale_start", "");
            this.saleEnd = jsonObject.isNull("sale_end") ? "" : jsonObject.optString("sale_end", "");
            this.giftPair = jsonObject.optBoolean("gift_pair", false);
            this.grantsBadge = jsonObject.optString("grants_badge", "").trim();
            this.maxPerUser = Math.max(0, jsonObject.optInt("max_per_user", 0));
            JSONArray bundle = jsonObject.optJSONArray("bundle_items");
            if (bundle != null) this.bundleItems = bundle;

        } catch (JSONException e) {
            e.printStackTrace();
        }

    }

    //sort by level
    @Override
    public int compareTo(SingleProductModel singleProductModel) {
        try {
            return this.level - singleProductModel.level;
        }catch(Exception excp){
            return 0;
        }
    }


    public String grabPrice(String currency, boolean priceOnly){
        String price = "0.0";
        for (int i=0;i < this.price.length();i++) {
            JSONObject priceEntry = null;
            try {
                priceEntry = this.price.getJSONObject(i);

                if (priceEntry.has("currency")){
                    currency = priceEntry.getString("currency");
                    if (currency.equals("AFIT")) {
                        price = priceEntry.getString("price");
                        break;
                    }
                }
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }

        if (priceOnly){
            return price;
        }
        return price + " " + currency;

    }
}
