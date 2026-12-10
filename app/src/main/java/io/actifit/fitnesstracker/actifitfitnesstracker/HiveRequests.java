package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;


import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;


import static io.actifit.fitnesstracker.actifitfitnesstracker.MainActivity.TAG;

public class HiveRequests {

    public List<String> hiveRPCNodes;
    private int currentNodeIndex = 0;
    public String hiveRPCUrl;
    private Context ctx;
    private RequestQueue queue;
    private Object requestTag;
    private JSONObject options;


    public HiveRequests(Context ctx) {
        this.ctx = ctx;
        //initialize nodes
        hiveRPCNodes = new ArrayList<>(Arrays.asList(ctx.getResources().getStringArray(R.array.hive_rpc_nodes)));

        //default RPC node
        hiveRPCUrl = hiveRPCNodes.get(currentNodeIndex);
        // Instantiate the RequestQueue.
        queue = ActifitQueue.scoped(ctx);
    }

    public void setOptions(JSONObject options){
        this.options = options;
        if (options.has("setRPC")){
            try {
                this.hiveRPCUrl = options.getString("setRPC");
                //if we manually set a node, we should probably reset the index or handle it differently
                //for now just override the current URL
            } catch (JSONException e) {
                e.printStackTrace();
            }
        }
    }

    public void getGlobalProps(final APIResponseListener listener) {
        getGlobalProps(listener, 0);
    }

    public void getGlobalProps(final APIResponseListener listener, final int retryCount) {
        try {
            String url = hiveRPCNodes.get(retryCount % hiveRPCNodes.size());
            performAPIRequest(url,
                    "{\"jsonrpc\":\"2.0\", \"method\":\"database_api.get_dynamic_global_properties\", \"id\":1}",
                    new APIResponseListener() {
                        @Override
                        public void onError(String errorMessage) {
                            if (retryCount < hiveRPCNodes.size() - 1) {
                                Log.d(TAG, "getGlobalProps failed on " + url + ", retrying with next node");
                                getGlobalProps(listener, retryCount + 1);
                            } else {
                                if (listener != null) listener.onError(errorMessage);
                            }
                        }

                        @Override
                        public void onResponse(JSONObject dynamicProps) {
                            if (listener != null) listener.onResponse(dynamicProps);
                        }
                    });

        } catch (JSONException e) {
            e.printStackTrace();
            if (listener != null) listener.onError(e.getMessage());
        }
    }

    /*
    @TargetApi(Build.VERSION_CODES.N)
    public JSONObject getGlobalProps(){
        CompletableFuture<JSONObject> future = this.grabGlobProps();

        try {
            JSONObject response = future.join();
            return response;
            // Handle the response
        } catch (Exception e) {
            e.printStackTrace();
            // Handle the exception
        }
        return new JSONObject();
    }

    @TargetApi(Build.VERSION_CODES.N)
    public CompletableFuture<JSONObject> grabGlobProps() {
        CompletableFuture<JSONObject> future = new CompletableFuture<>();

        String url = "https://api.hive.blog";

        // Create the JSON object for the request body
        JSONObject jsonBody = new JSONObject();
        try {
            jsonBody.put("jsonrpc", "2.0");
            jsonBody.put("method", "database_api.get_dynamic_global_properties");
            jsonBody.put("id", 1);
        } catch (JSONException e) {
            e.printStackTrace();
            future.completeExceptionally(e);
            return future;
        }

        JsonObjectRequest request = new JsonObjectRequest(Request.Method.POST, url, jsonBody,
                new Response.Listener<JSONObject>() {
                    @Override
                    public void onResponse(JSONObject response) {
                        future.complete(response);
                    }
                },
                new Response.ErrorListener() {
                    @Override
                    public void onErrorResponse(VolleyError error) {
                        future.completeExceptionally(error);
                    }
                });

        // Add the request to the RequestQueue
        RequestQueue requestQueue = Volley.newRequestQueue(ctx);
        requestQueue.add(request);

        return future;
    }*/


    @TargetApi(Build.VERSION_CODES.N)
    public JSONArray getComments(JSONObject params) {
        JSONArray outcome = new JSONArray();
        CompletableFuture<JSONArray> future = this.processRequest(ctx.getString(R.string.get_post_comments), params);
        try {
            JSONArray result = future.join(); // Waits for the future to complete and returns the result
            return result;
        } catch (Exception e) {
            e.printStackTrace();
            return outcome;
        }
    }



    @TargetApi(Build.VERSION_CODES.N)
    public JSONArray getAccountPosts(JSONObject params){
        JSONArray outcome = new JSONArray();
        CompletableFuture<JSONArray> future = this.processRequest(ctx.getString(R.string.get_account_posts), params);
        try {
            JSONArray result = future.join(); // Waits for the future to complete and returns the result
            return result;
        } catch (Exception e) {
            e.printStackTrace();
            return outcome;
        }
    }

    @TargetApi(Build.VERSION_CODES.N)
    public JSONArray getRankedPosts(JSONObject params){
        JSONArray outcome = new JSONArray();
        CompletableFuture<JSONArray> future = this.processRequest(ctx.getString(R.string.get_ranked_posts), params);
        try {
            JSONArray result = future.join(); // Waits for the future to complete and returns the result
            return result;
        } catch (Exception e) {
            e.printStackTrace();
            return outcome;
        }
    }




    /** Callback for the async DHF proposal-vote lookup. */
    public interface VoteStatusListener {
        void onResult(boolean hasVoted);
        void onError();
    }

    /**
     * Checks on-chain whether {@code username} has an active vote for DHF proposal
     * {@code proposalId}. Non-blocking; result is delivered on {@code listener}.
     * Uses condenser_api.list_proposal_votes ordered by_voter_proposal, starting at
     * [voter, proposalId] with limit 1 — the single returned vote matches only when the
     * user has voted for exactly that proposal.
     */
    @TargetApi(Build.VERSION_CODES.N)
    public void hasVotedForProposal(final String username, final int proposalId,
                                    final VoteStatusListener listener) {
        JSONArray params = new JSONArray();
        try {
            JSONArray start = new JSONArray();
            start.put(username);
            start.put(proposalId);
            params.put(start);                 // start: [voter, proposalId]
            params.put(1);                     // limit
            params.put("by_voter_proposal");   // order
            params.put("ascending");           // order_direction
            params.put("all");                 // status
        } catch (Exception e) {
            e.printStackTrace();
        }

        processRequest(ctx.getString(R.string.list_proposal_votes), params)
                .thenAccept(result -> {
                    try {
                        boolean voted = false;
                        if (result != null && result.length() > 0) {
                            JSONObject vote = result.getJSONObject(0);
                            String voter = vote.optString("voter", "");
                            JSONObject proposal = vote.optJSONObject("proposal");
                            int returnedId = (proposal != null)
                                    ? proposal.optInt("proposal_id", -1) : -1;
                            voted = username.equalsIgnoreCase(voter) && returnedId == proposalId;
                        }
                        if (listener != null) listener.onResult(voted);
                    } catch (Exception e) {
                        e.printStackTrace();
                        if (listener != null) listener.onError();
                    }
                })
                .exceptionally(ex -> {
                    ex.printStackTrace();
                    if (listener != null) listener.onError();
                    return null;
                });
    }

    @TargetApi(Build.VERSION_CODES.N)
    public CompletableFuture<JSONArray> processRequest(String method, JSONObject params) {
        return processRequestWithRetry(method, params, 0);
    }

    // overload for RPC methods (e.g. condenser_api) that expect positional array params
    @TargetApi(Build.VERSION_CODES.N)
    public CompletableFuture<JSONArray> processRequest(String method, JSONArray params) {
        return processRequestWithRetry(method, params, 0);
    }

    public void setRequestTag(Object requestTag) {
        this.requestTag = requestTag;
    }

    public void cancelRequests(Object requestTag) {
        if (requestTag != null) {
            queue.cancelAll(requestTag);
        }
    }

    @TargetApi(Build.VERSION_CODES.N)
    private CompletableFuture<JSONArray> processRequestWithRetry(String method, Object params, final int retryCount) {
        CompletableFuture<JSONArray> future = new CompletableFuture<>();
        String currentUrl = hiveRPCNodes.get(retryCount % hiveRPCNodes.size());
        JsonObjectRequest request;
        try {
            request = new JsonObjectRequest(Request.Method.POST,
                    currentUrl, null, response -> {
                try {
                    //If successful, update the global hiveRPCUrl for future requests
                    hiveRPCUrl = currentUrl;
                    currentNodeIndex = retryCount % hiveRPCNodes.size();

                    JSONArray postArray = response.getJSONArray("result");
                    future.complete(postArray);
                } catch (JSONException e) {
                    e.printStackTrace();
                    future.completeExceptionally(e);
                }
            },error -> {
                if (retryCount < hiveRPCNodes.size() - 1) {
                    Log.d(TAG, "Request failed on " + currentUrl + " for method " + method + ", retrying with next node. Error: " + error.getMessage());
                    processRequestWithRetry(method, params, retryCount + 1)
                            .thenAccept(future::complete)
                            .exceptionally(ex -> {
                                future.completeExceptionally(ex);
                                return null;
                            });
                } else {
                    error.printStackTrace();
                    future.completeExceptionally(error);
                }
            }){
                @Override
                public byte[] getBody() {
                    return prepareJSONReq(method, params);
                }
                @Override
                public String getBodyContentType() {
                    return "application/json";
                }

            };

            int timeoutMs = 15000; // 15 seconds
            request.setRetryPolicy(new DefaultRetryPolicy(
                    timeoutMs,
                    DefaultRetryPolicy.DEFAULT_MAX_RETRIES,
                    DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));
            if (requestTag != null) {
                request.setTag(requestTag);
            }

            queue.add(request);

        }catch(Exception exception){
            if (retryCount < hiveRPCNodes.size() - 1) {
                processRequestWithRetry(method, params, retryCount + 1)
                        .thenAccept(future::complete)
                        .exceptionally(ex -> {
                            future.completeExceptionally(ex);
                            return null;
                        });
            } else {
                exception.printStackTrace();
                future.completeExceptionally(exception);
            }
        }
        return future;
    }

    private byte[] prepareJSONReq(String method, Object params){
        JSONObject jsonRequest = new JSONObject();
        try {
            jsonRequest.put("jsonrpc", "2.0");

            jsonRequest.put("method", method);
            if (params!=null) {
                jsonRequest.put("params", params);
            }
            jsonRequest.put("id", 1);

        } catch (JSONException e) {
            e.printStackTrace();
        }
        return jsonRequest.toString().getBytes();
    }

    private void performAPIRequest(String url, String request, final APIResponseListener listener) throws JSONException {
        //RequestQueue requestQueue = Volley.newRequestQueue(ctx );

        JsonObjectRequest jsonObjectRequest = new JsonObjectRequest(
                Request.Method.POST,
                url,
                new JSONObject(request),
                new Response.Listener<JSONObject>() {
                    @Override
                    public void onResponse(JSONObject response) {
                        try {
                            // Step 2: Handle the API response
                            JSONObject dynamicProps = response.getJSONObject("result");

                            if (dynamicProps != null) {


                                // Step 5: Invoke the listener with the serialized transaction
                                if (listener != null) {
                                    listener.onResponse(dynamicProps);
                                }
                            }
                        } catch (JSONException e) {
                            Log.e(TAG, "JSONException: " + e.getMessage());
                        }
                    }
                },
                new Response.ErrorListener() {
                    @Override
                    public void onErrorResponse(VolleyError error) {
                        Log.e(TAG, "Volley request failed with error: " + error.getMessage());
                        if (listener != null) {
                            listener.onError(error.getMessage());
                        }
                    }
                }
        );

        queue.add(jsonObjectRequest);
    }



    //to handle multiple successive calls
    public interface APIResponseListener {
        //void onResponse(byte[] serializedTransaction);
        void onError(String errorMessage);

        void onResponse(JSONObject dynamicProps);
    }
}
