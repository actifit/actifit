package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;

import com.android.volley.Cache;
import com.android.volley.NoConnectionError;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.NoCache;
import com.android.volley.toolbox.Volley;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * One Volley queue for the whole app.
 *
 * Every Volley.newRequestQueue() starts 5 threads that never stop, and its cache thread reads
 * the header of every cached response into memory again. The app used to make one per screen
 * and per call, so memory grew with use until the app crashed with OutOfMemoryError (Play
 * vitals, build 86, mostly inside DiskBasedCache.initialize).
 *
 * scoped() keeps the old per-caller behaviour without that cost: it returns a RequestQueue
 * whose add() hands requests to the shared queue, and whose cancelAll()/stop() cancel only
 * the requests added through it. It starts no threads and holds no cache of its own.
 */
public final class ActifitQueue {

    private static RequestQueue shared;

    private ActifitQueue() {}

    private static synchronized RequestQueue shared(Context ctx) {
        if (shared == null) shared = Volley.newRequestQueue(ctx.getApplicationContext());
        return shared;
    }

    /** A queue for one screen or call; cancelling or stopping it leaves other callers' requests alone. */
    public static RequestQueue scoped(Context ctx) {
        return new Scoped(shared(ctx));
    }

    static final class Scoped extends RequestQueue {
        private final RequestQueue target;
        // weak: a finished request is dropped by the shared queue, then collected from here too
        private final Set<Request<?>> mine =
                Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

        Scoped(RequestQueue target) {
            // never started, so the cache and network passed here are never used
            super(new NoCache(), request -> { throw new NoConnectionError(); }, 1, target.getResponseDelivery());
            this.target = target;
        }

        @Override
        public <T> Request<T> add(Request<T> request) {
            // Volley lets one request per cache key wait on the network at a time, and a POST's key is
            // just its URL: on one shared queue every Hive RPC POST would run one after another
            if (request.getMethod() != Request.Method.GET) request.setShouldCache(false);
            mine.add(request);
            return target.add(request);
        }

        @Override
        public void cancelAll(RequestFilter filter) {
            List<Request<?>> snapshot;
            synchronized (mine) {
                snapshot = new ArrayList<>(mine);
            }
            for (Request<?> r : snapshot) {
                if (filter.apply(r)) r.cancel();
            }
        }

        @Override
        public void cancelAll(final Object tag) {
            if (tag == null) throw new IllegalArgumentException("Cannot cancelAll with a null tag");
            cancelAll(r -> r.getTag() == tag);
        }

        @Override
        public void start() {
            // the shared queue is already running
        }

        @Override
        public void stop() {
            // stopping a private queue meant its pending requests were never delivered
            cancelAll(r -> true);
        }

        @Override
        public Cache getCache() {
            return target.getCache();
        }

        @Override
        public int getSequenceNumber() {
            return target.getSequenceNumber();
        }

        @Override
        public <T> void addRequestFinishedListener(RequestFinishedListener<T> listener) {
            target.addRequestFinishedListener(listener);
        }

        @Override
        public <T> void removeRequestFinishedListener(RequestFinishedListener<T> listener) {
            target.removeRequestFinishedListener(listener);
        }

        @Override
        public void addRequestEventListener(RequestEventListener listener) {
            target.addRequestEventListener(listener);
        }

        @Override
        public void removeRequestEventListener(RequestEventListener listener) {
            target.removeRequestEventListener(listener);
        }
    }
}
