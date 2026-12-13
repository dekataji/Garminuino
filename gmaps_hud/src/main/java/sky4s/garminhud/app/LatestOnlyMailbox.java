package sky4s.garminhud.app;

import java.util.LinkedHashMap;
import java.util.Map;

/** Latest value per key. A burst cannot build a stale work queue. */
final class LatestOnlyMailbox<K, V> {
    private final Map<K, V> mPending = new LinkedHashMap<>();
    private boolean mClosed;

    /** Returns true when an older pending value was replaced. */
    synchronized boolean offer(K key, V value) {
        if (mClosed || key == null || value == null) {
            return false;
        }
        boolean replaced = mPending.containsKey(key);
        // Reinsert so the newest source is taken last among distinct sources.
        mPending.remove(key);
        mPending.put(key, value);
        notifyAll();
        return replaced;
    }

    synchronized V take() throws InterruptedException {
        while (!mClosed && mPending.isEmpty()) {
            wait();
        }
        if (mPending.isEmpty()) {
            return null;
        }
        K key = mPending.keySet().iterator().next();
        return mPending.remove(key);
    }

    synchronized int size() {
        return mPending.size();
    }

    synchronized void close() {
        mClosed = true;
        mPending.clear();
        notifyAll();
    }
}
