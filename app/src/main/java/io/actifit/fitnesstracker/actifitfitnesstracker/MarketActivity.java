package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.view.View;
import androidx.core.content.ContextCompat;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Toast;
import android.util.Log;
import android.widget.ListView;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;

public class MarketActivity extends BaseActivity {

    private ListView marketView;
    /** Every gadget the market lists; productList is what the filter shows of it. */
    private final ArrayList<SingleProductModel> allProducts = new ArrayList<>();
    private ArrayList<SingleProductModel> productList;
    private ActifitProgressDialog progress;
    private ProductAdapter productAdapter;
    private JSONArray consumedProducts;
    private JSONArray nonConsumedProducts;
    public static Double afitBalance = 0.0;

    JSONObject afitPrice;
    RequestQueue queue = null;

    @Override
    protected void onResume() {
        super.onResume();
        if (queue==null){
            queue = ActifitQueue.scoped(this);
        }
        loadBalance(queue);
        // An action signed earlier whose confirm never got through (e.g. a HIVE payment): settle it now.
        if (MainActivity.username != null && !MainActivity.username.isEmpty()) {
            GadgetApi.resumePending(this, MainActivity.username, (ok, msg) -> {
                if (isFinishing() || isDestroyed()) return;
                if (msg != null) Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                if (ok) {
                    loadBalance(queue);
                    if (afitPrice != null) proceedLoading();
                }
                if (productAdapter != null) productAdapter.notifyDataSetChanged(); // re-enable the card
            });
            if (productAdapter != null) productAdapter.notifyDataSetChanged(); // grey cards being settled
        }
    }

    private void loadBalance(RequestQueue queue){
        //fetch user balance on actifit.io
        if (MainActivity.username.equals("") || MainActivity.username.length() <1){
            return;
        }
        String balanceUrl = Utils.apiUrl(this)+getString(R.string.user_balance_api_url)+MainActivity.username;

        //display header
        //actifitBalanceLbl.setVisibility(View.VISIBLE);
        // Request the balance of the user while expecting a JSON response
        JsonObjectRequest balanceRequest = new JsonObjectRequest
                (Request.Method.GET, balanceUrl, null, new Response.Listener<JSONObject>() {
                    @Override
                    public void onResponse(JSONObject response) {
                        //hide dialog
                        if (progress != null && progress.isShowing())
                            progress.hide();
                        // Display the result
                        try {
                            //grab current token count
                            afitBalance = Double.parseDouble(response.getString("tokens"));
                        }catch(JSONException e){
                            //hide dialog
                            Log.e(MainActivity.TAG, "AFIT balance load error");
                        }
                    }
                }, new Response.ErrorListener() {

                    @Override
                    public void onErrorResponse(VolleyError error) {
                        //hide dialog
                        Log.e(MainActivity.TAG, "AFIT balance load error");
                    }
                });

        // Add balance request to be processed
        queue.add(balanceRequest);
    }

    /** Light snow over the market while any holiday gadget is on sale (#78). */
    private void showSaleSnow() {
        boolean holidaySale = false;
        for (SingleProductModel p : allProducts) if (p.specialevent && p.onSale) { holidaySale = true; break; }
        SnowfallView snow = findViewById(R.id.market_snowfall);
        if (holidaySale) snow.setFlakeColor(ContextCompat.getColor(this, R.color.holiday_snow_on_surface));
        snow.setVisibility(holidaySale ? View.VISIBLE : View.GONE);
    }

    private static final String SORT_PREF = "market_sort";
    private int sortMode = SingleProductModel.SORT_SEASONAL;

    /** Sort chips under the header; the choice is remembered, seasonal first by default. */
    private void setupSortChips() {
        android.content.SharedPreferences prefs = getSharedPreferences("actifitSets", MODE_PRIVATE);
        java.util.List<Integer> chips = java.util.Arrays.asList(R.id.market_sort_seasonal,
                R.id.market_sort_price_low, R.id.market_sort_price_high, R.id.market_sort_name);
        sortMode = prefs.getInt(SORT_PREF, SingleProductModel.SORT_SEASONAL);
        if (sortMode < 0 || sortMode >= chips.size()) sortMode = SingleProductModel.SORT_SEASONAL;
        com.google.android.material.chip.ChipGroup group = findViewById(R.id.market_sort_chips);
        group.check(chips.get(sortMode));
        group.setOnCheckedStateChangeListener((g, checkedIds) -> {
            int mode = checkedIds.isEmpty() ? -1 : chips.indexOf(checkedIds.get(0));
            if (mode < 0 || mode == sortMode) return;
            sortMode = mode;
            prefs.edit().putInt(SORT_PREF, mode).apply();
            applyFilter();
            marketView.setSelection(0);
        });
    }

    private static final String AVAILABLE_PREF = "market_available";
    private boolean availableOnly;
    /** Gadgets whose server buy check was asked in this load (one call each, never repeated). */
    private final java.util.Set<String> serverAsked = new java.util.HashSet<>();
    /**
     * Buy-check answers kept for a few minutes across reloads and rotations: the check shares its
     * 60-a-minute limit with the HIVE price quote. "user|gadget" -> {answer, time}; no answer isn't kept.
     */
    private static final java.util.Map<String, Object[]> SERVER_ANSWERS = new java.util.HashMap<>();
    private static final long SERVER_ANSWER_MS = 5 * 60 * 1000L;

    /** "Available to me" next to the sort chips: off by default, remembered; logged in only. */
    private void setupAvailableToggle() {
        android.content.SharedPreferences prefs = getSharedPreferences("actifitSets", MODE_PRIVATE);
        com.google.android.material.chip.Chip toggle = findViewById(R.id.market_available_toggle);
        boolean loggedIn = MainActivity.username != null && !MainActivity.username.isEmpty();
        toggle.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        findViewById(R.id.market_filter_divider).setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        availableOnly = loggedIn && prefs.getBoolean(AVAILABLE_PREF, false);
        toggle.setChecked(availableOnly);
        toggle.setOnCheckedChangeListener((b, checked) -> {
            if (checked == availableOnly) return;
            availableOnly = checked;
            prefs.edit().putBoolean(AVAILABLE_PREF, checked).apply();
            applyFilter();
            marketView.setSelection(0);
        });
        findViewById(R.id.market_available_show_all).setOnClickListener(v -> toggle.setChecked(false));
    }

    /** Rebuilds the shown list from every gadget: the filter, then the sort. */
    private void applyFilter() {
        if (availableOnly) askServer(); // first: a kept answer applies to this pass
        productList.clear();
        for (SingleProductModel p : allProducts) {
            if (!availableOnly || p.availableToMe()) productList.add(p);
        }
        Collections.sort(productList, SingleProductModel.sortBy(sortMode));
        if (productAdapter != null) productAdapter.notifyDataSetChanged();
        boolean empty = availableOnly && productAdapter != null && productList.isEmpty();
        findViewById(R.id.market_available_empty).setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    /**
     * An Arena Challenge requirement is known only from the server's buy check (60 a minute),
     * so it is asked only with the filter on, and only for a gadget that is otherwise buyable.
     * No answer keeps it listed: the buy is checked again anyway.
     */
    private void askServer() {
        String user = MainActivity.username;
        if (user == null || user.isEmpty()) return;
        for (SingleProductModel p : allProducts) {
            if (p.nonConsumedCopy != SingleProductModel.NOCOPY || p.serverBuyable != null
                    || !p.needsServerCheck() || !p.buyableHere() || !serverAsked.add(p.id)) continue;
            String key = user + "|" + p.id;
            Object[] kept = SERVER_ANSWERS.get(key);
            if (kept != null && System.currentTimeMillis() - (Long) kept[1] < SERVER_ANSWER_MS) {
                p.serverBuyable = (Boolean) kept[0];
                continue; // applyFilter builds the list right after, with this answer
            }
            GadgetApi.buyCheck(this, user, p.id, answer -> {
                if (answer != null) SERVER_ANSWERS.put(key, new Object[]{answer, System.currentTimeMillis()});
                if (isFinishing() || isDestroyed() || !allProducts.contains(p)) return;
                p.serverBuyable = answer;
                if (Boolean.FALSE.equals(answer) && availableOnly) applyFilter();
            });
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.market_page);

        marketView = findViewById(R.id.productList);
        productList = new ArrayList<SingleProductModel>();
        setupSortChips();
        setupAvailableToggle();

        // Instantiate the RequestQueue.
        queue = ActifitQueue.scoped(this);


        //load AFIT price
        //grab AFIT price to calculate HIVE price
        String afitPriceUrl = Utils.apiUrl(this)+ getString(R.string.afit_price_he);

        //grab auth token for logged in user
        JsonObjectRequest afitPriceReq = new JsonObjectRequest(Request.Method.GET,
                afitPriceUrl, null,
                new Response.Listener<JSONObject>() {

                    @Override
                    public void onResponse(JSONObject response) {
                        //store token for reuse when saving settings
                        Log.d(MainActivity.TAG, response.toString());
                        afitPrice = response;
                        proceedLoading();
                    }

                },
                new Response.ErrorListener() {
                    @Override
                    public void onErrorResponse(VolleyError error) {
                        // error
                        Log.e(MainActivity.TAG, "AFIT price load error");
                        proceedLoading();
                    }
                });

        queue.add(afitPriceReq);


    }

    private void proceedLoading(){

        final SharedPreferences sharedPreferences = getSharedPreferences("actifitSets",MODE_PRIVATE);

        //refresh user login
        if (!MainActivity.username.equals("")) {
            String pkey = sharedPreferences.getString("actifitPst", "");

            //authorize user login based on credentials if user is already verified
            if (!pkey.equals("")) {
                String loginAuthUrl = Utils.apiUrl(this)+ getString(R.string.login_auth);


                JSONObject loginSettings = new JSONObject();
                try {
                    loginSettings.put(getString(R.string.username_param), MainActivity.username);
                    loginSettings.put(getString(R.string.pkey_param), pkey);
                    loginSettings.put(getString(R.string.bchain_param), "HIVE");//default always HIVE
                    loginSettings.put(getString(R.string.keeploggedin_param), false);//TODO make dynamic
                    loginSettings.put(getString(R.string.login_source), getString(R.string.android) + BuildConfig.VERSION_NAME);
                } catch (JSONException e) {
                    //Log.e(MainActivity.TAG, e.getMessage());
                }
                AgeGate.putBracket(loginSettings);

                //grab auth token for logged in user
                JsonObjectRequest loginRequest = new JsonObjectRequest(Request.Method.POST,
                        loginAuthUrl, loginSettings,
                        response -> {
                            //store token for reuse when saving settings
                            try {
                                if (response.has("success")) {
                                    LoginActivity.accessToken = response.getString(getString(R.string.login_token));
                                }
                            } catch (JSONException e) {
                                e.printStackTrace();
                            }
                        },
                        error -> {
                            // error
                            if (AgeGate.blockIfRestricted(MarketActivity.this, error)) return;
                            Log.e(MainActivity.TAG, "Login error");
                        });

                queue.add(loginRequest);
            }


            loadBalance(queue);

        //connect to our products API
        String productsUrl = Utils.apiUrl(this)+getString(R.string.products_link);

        progress = new ActifitProgressDialog(this);

        progress.setMessage(getString(R.string.loading_products));
        progress.show();


        // Request the transactions of the user first via JsonArrayRequest
        // according to our data format
        JsonArrayRequest transactionRequest = new JsonArrayRequest(Request.Method.GET,
                productsUrl, null, new Response.Listener<JSONArray>(){

            @Override
            public void onResponse(JSONArray productListArray) {

                // Handle the result
                try {

                    //grab user rank
                    String userRank = sharedPreferences.getString("userRank", "0");
                    // a reload (a settled purchase) replaces the list rather than adding to it
                    allProducts.clear();
                    serverAsked.clear();

                    for (int i = 0; i < productListArray.length(); i++) {
                        // Retrieve each JSON object within the JSON array
                        JSONObject jsonObject = productListArray.getJSONObject(i);

                        SingleProductModel postEntry = new SingleProductModel(jsonObject, afitPrice);
                        postEntry.bundleNames = SingleProductModel.bundleNames(postEntry.bundleItems, productListArray);

                        postEntry.nonConsumedCopy = SingleProductModel.NOCOPY;
                        int totalBought = 0;

                        //intialize remainingboosts
                        postEntry.remainingBoosts = postEntry.validityVal;

                        if (nonConsumedProducts!=null) {

                            //check if we have a bought or active version of this product already to flag it accordingly
                            for (int ii = 0; ii < nonConsumedProducts.length(); ii++) {
                                JSONObject nonConsumedEntry = nonConsumedProducts.getJSONObject(ii);
                                if (nonConsumedEntry.get("gadget").equals(postEntry.id)) {
                                    //match found, let's flag accordingly as bought or active
                                    boolean isActiveCopy = nonConsumedEntry.get("status").equals("active");
                                    if (postEntry.nonConsumedCopy == SingleProductModel.NOCOPY
                                            || (isActiveCopy && postEntry.nonConsumedCopy != SingleProductModel.ACTIVECOPY)) {
                                        postEntry.nonConsumedCopy = isActiveCopy
                                                ? SingleProductModel.ACTIVECOPY : SingleProductModel.BOUGHTCOPY;
                                        postEntry.beneficiary = "";
                                        if (isActiveCopy && nonConsumedEntry.has("benefic")
                                                && !nonConsumedEntry.isNull("benefic")) {
                                            Object beneficiary = nonConsumedEntry.opt("benefic");
                                            if (beneficiary instanceof String) {
                                                postEntry.beneficiary = ((String) beneficiary).trim();
                                            }
                                        }
                                        // Reset the representative copy baseline before recalculating posts consumed.
                                        postEntry.remainingBoosts = postEntry.validityVal;
                                        JSONArray postsConsumed = nonConsumedEntry.getJSONArray("posts_consumed");
                                        if (postsConsumed != null && postsConsumed.length() > 0) {
                                            int span = nonConsumedEntry.getInt("span");
                                            int consumed = postsConsumed.length();
                                            postEntry.remainingBoosts -= consumed;
                                        }
                                    }
                                    //break;
                                    totalBought += 1;
                                }
                            }
                        }
                        postEntry.totalBought = totalBought;

                        int consumed_cnt = 0;

                        if (consumedProducts!=null) {
                            for (int k = 0; k < consumedProducts.length(); k++) {
                                // Retrieve each JSON object within the JSON array
                                JSONObject jsObject = consumedProducts.getJSONObject(k);
                                //validate this is a matching consumed gadget
                                if (postEntry.id.equals(jsObject.getString("gadget"))) {
                                    consumed_cnt += 1;
                                }
                            }
                        }
                        postEntry.totalConsumed = consumed_cnt;

                        //only go through item if its active and is a game
                        if (postEntry.active && postEntry.type.equals(getString(R.string.gameGadget))) {
                            //by default, set as true. Turn false if any does not meet
                            postEntry.allReqtsMet = true;
                            if (postEntry.requirements != null) {
                                for (int j = 0; j < postEntry.requirements.length(); j++) {
                                    JSONObject reqEntry = postEntry.requirements.getJSONObject(j);


                                    //fill in requirements status
                                    if (SingleProductModel.isServerChecked(reqEntry)) {
                                        // the app can't count these; Buy stays on and the server's buy check decides
                                    } else if (reqEntry.has("item")) {
                                        if (reqEntry.getString("item").equals("User Rank")) {
                                            if (Double.parseDouble(userRank) >= Integer.parseInt(reqEntry.getString("level"))) {
                                                reqEntry.put("reqtMet", true);
                                            } else {
                                                reqEntry.put("reqtMet", false);
                                                postEntry.allReqtsMet = false;
                                            }
                                        } else if (SingleProductModel.isAfitReqt(reqEntry)) {
                                            if (MainActivity.userFullBalance >= Integer.parseInt(reqEntry.getString("count"))) {
                                                reqEntry.put("reqtMet", true);
                                            } else {
                                                reqEntry.put("reqtMet", false);
                                                postEntry.allReqtsMet = false;
                                            }
                                        } else {
                                            //check if requirement is met
                                            int consumed_count = 0;
                                            if (consumedProducts!=null) {
                                                for (int k = 0; k < consumedProducts.length(); k++) {
                                                    // Retrieve each JSON object within the JSON array
                                                    JSONObject jsObject = consumedProducts.getJSONObject(k);
                                                    //validate this is a matching consumed gadget
                                                    if (reqEntry.getString("item").equals(jsObject.getString("gadget_name"))
                                                            && reqEntry.optString("level").equals(jsObject.optString("gadget_level"))) {
                                                        consumed_count += 1;
                                                    }
                                                }
                                            }
                                            //postEntry.totalConsumed = consumed_count;
                                            int consumed_target = Integer.parseInt(reqEntry.getString("count"));
                                            if (consumed_count >= consumed_target) {
                                                reqEntry.put("reqtMet", true);
                                            } else {
                                                reqEntry.put("reqtMet", false);
                                                postEntry.allReqtsMet = false;
                                            }
                                        }
                                    }
                                }
                            }

                            //check if product has beneficiary (friend) recipient
                            for (int j=0;j< postEntry.boosts.length();j++) {
                                JSONObject reqEntry = postEntry.boosts.getJSONObject(j);

                                // optString: one boost without the field must not blank the whole Market
                                if (SingleProductModel.isFriendBoost(reqEntry)) {
                                    //flag it as friend rewarding
                                    postEntry.isFriendRewarding = true;
                                }
                            }
                            // Frosty Friend (#78): bought copies need a friend, gift copies activate alone
                            postEntry.recountCopies(nonConsumedProducts);
                            postEntry.limitCopies = SingleProductModel.limitCopies(postEntry.id,
                                    nonConsumedProducts, consumedProducts);

                            //check whether product is purchasable or not


                            //only append product if it is active and is a gaming product
                            //if (postEntry.active && postEntry.type.equals(getString(R.string.gameGadget))) {

                            //skip event products that are switched off, and anything outside its sale
                            //window, unless the user holds a copy: the market is where it is activated
                            postEntry.onSale = SingleProductModel.onSale(postEntry.rewardOnly, postEntry.specialevent, postEntry.saleStart,
                                    postEntry.saleEnd, System.currentTimeMillis());
                            boolean owned = postEntry.nonConsumedCopy != SingleProductModel.NOCOPY;
                            if (!owned && ((postEntry.specialevent && !postEntry.active) || !postEntry.onSale)) {
                                //skip it
                            }else{
                                allProducts.add(postEntry);
                            }
                        }
                    }

                    // Create the adapter to convert the array to views
                    String pkey = sharedPreferences.getString("actifitPst", "");
                    productList.clear();
                    productAdapter = new ProductAdapter(MarketActivity.this, productList,
                            MainActivity.username, pkey);
                    productAdapter.onStateChanged = MarketActivity.this::applyFilter;

                    marketView.setAdapter(productAdapter);
                    applyFilter();
                    showSaleSnow();

                    //hide dialog
                    progress.hide();
                    //actifitTransactions.setText("Response is: "+ response);

                }catch(JSONException jsex){
                    jsex.printStackTrace();
                }catch (Exception e) {
                    //hide dialog
                    progress.hide();
                    //actifitTransactionsError.setVisibility(View.VISIBLE);
                    e.printStackTrace();
                }

            }
        }, new Response.ErrorListener() {
            @Override
            public void onErrorResponse(VolleyError error) {
                //hide dialog
                progress.hide();
                //actifitTransactionsView.setText("Unable to fetch balance");
                //actifitTransactionsError.setVisibility(View.VISIBLE);
            }
        });



            //load consumed products
            String consumedProductsUrl = Utils.apiUrl(this)+getString(R.string.consumed_gadgets_link) + MainActivity.username;
            JsonArrayRequest consumedProductsReq = new JsonArrayRequest(Request.Method.GET,
                    consumedProductsUrl, null, new Response.Listener<JSONArray>() {

                @Override
                public void onResponse(JSONArray productListArray) {

                    // Handle the result
                    try {
                        consumedProducts = productListArray;

                        //when consumed products have been loaded, then load the product list

                        // Add transaction request to be processed
                        queue.add(transactionRequest);


                        // Create the adapter to convert the array to views
                        //actifitTransactions.setText("Response is: "+ response);
                    } catch (Exception e) {
                        //hide dialog
                        //progress.hide();
                        //actifitTransactionsError.setVisibility(View.VISIBLE);
                        e.printStackTrace();
                    }

                }
            }, new Response.ErrorListener() {
                @Override
                public void onErrorResponse(VolleyError error) {
                    //hide dialog
                    //progress.hide();
                    //actifitTransactionsView.setText("Unable to fetch balance");
                    //actifitTransactionsError.setVisibility(View.VISIBLE);
                }
            });


            //load non-consumed products
            String nonConsumedProductsUrl = Utils.apiUrl(this)+getString(R.string.non_consumed_gadgets_link) + MainActivity.username;
            JsonArrayRequest nonConsumedProductsReq = new JsonArrayRequest(Request.Method.GET,
                    nonConsumedProductsUrl, null, new Response.Listener<JSONArray>() {

                @Override
                public void onResponse(JSONArray productListArray) {

                    // Handle the result
                    try {
                        nonConsumedProducts = productListArray;

                        //after we have loaded  the nonconsumed products list, load the consumed ones

                        queue.add(consumedProductsReq);

                        // Create the adapter to convert the array to views
                        //actifitTransactions.setText("Response is: "+ response);
                    } catch (Exception e) {
                        //hide dialog
                        //progress.hide();
                        //actifitTransactionsError.setVisibility(View.VISIBLE);
                        e.printStackTrace();
                    }

                }
            }, new Response.ErrorListener() {
                @Override
                public void onErrorResponse(VolleyError error) {
                    //hide dialog
                    //progress.hide();
                    //actifitTransactionsView.setText("Unable to fetch balance");
                    //actifitTransactionsError.setVisibility(View.VISIBLE);
                }
            });


            queue.add(nonConsumedProductsReq);


        }

        //transactionRequest.setRetryPolicy(new DefaultRetryPolicy(15000, DefaultRetryPolicy.DEFAULT_MAX_RETRIES, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));

    }

    @Override
    protected void onPause()
    {
        super.onPause();
        if ( progress!=null){
            progress.dismiss();
        }
    }

    @Override
    public void onDestroy(){
        super.onDestroy();
        if ( progress!=null){
            progress.dismiss();
        }
    }

}
