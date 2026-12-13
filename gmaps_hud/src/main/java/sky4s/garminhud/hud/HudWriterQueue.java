package sky4s.garminhud.hud;

import java.util.ArrayList;
import java.util.List;

/**
 * Bounded priority queue for HUD packets.
 *
 * <p>Higher priority wins. Equal priority is FIFO. A pending packet with the
 * same coalesce key is replaced only by an equal or higher priority packet.
 * This keeps a stale speed or time packet from delaying an arrow.</p>
 */
final class HudWriterQueue<T> {
    static final class Entry<T> {
        final T value;
        final int priority;
        final String coalesceKey;
        final long sequence;

        Entry(T value, int priority, String coalesceKey, long sequence) {
            this.value = value;
            this.priority = priority;
            this.coalesceKey = coalesceKey;
            this.sequence = sequence;
        }
    }

    enum OfferResult {
        ACCEPTED,
        REPLACED,
        DROPPED_LOWER_PRIORITY,
        DROPPED_FULL
    }

    static final class Offer<T> {
        final OfferResult result;
        final T evicted;

        Offer(OfferResult result, T evicted) {
            this.result = result;
            this.evicted = evicted;
        }
    }

    private final int mCapacity;
    private final List<Entry<T>> mEntries = new ArrayList<>();
    private long mSequence;
    private boolean mClosed;

    HudWriterQueue(int capacity) {
        mCapacity = Math.max(1, capacity);
    }

    synchronized Offer<T> offer(T value, int priority, String coalesceKey) {
        if (mClosed || value == null) {
            return new Offer<>(OfferResult.DROPPED_FULL, null);
        }
        if (coalesceKey != null) {
            for (int i = 0; i < mEntries.size(); i++) {
                Entry<T> old = mEntries.get(i);
                if (coalesceKey.equals(old.coalesceKey)) {
                    if (priority < old.priority) {
                        return new Offer<>(OfferResult.DROPPED_LOWER_PRIORITY, null);
                    }
                    T evicted = mEntries.remove(i).value;
                    mEntries.add(new Entry<>(value, priority, coalesceKey, ++mSequence));
                    notifyAll();
                    return new Offer<>(OfferResult.REPLACED, evicted);
                }
            }
        }
        if (mEntries.size() >= mCapacity) {
            int lowest = lowestPriorityIndex();
            if (lowest < 0 || priority <= mEntries.get(lowest).priority) {
                return new Offer<>(OfferResult.DROPPED_FULL, null);
            }
            T evicted = mEntries.remove(lowest).value;
            mEntries.add(new Entry<>(value, priority, coalesceKey, ++mSequence));
            notifyAll();
            return new Offer<>(OfferResult.REPLACED, evicted);
        }
        mEntries.add(new Entry<>(value, priority, coalesceKey, ++mSequence));
        notifyAll();
        return new Offer<>(OfferResult.ACCEPTED, null);
    }

    synchronized Entry<T> take() throws InterruptedException {
        while (!mClosed && mEntries.isEmpty()) {
            wait();
        }
        if (mEntries.isEmpty()) {
            return null;
        }
        int best = 0;
        for (int i = 1; i < mEntries.size(); i++) {
            Entry<T> candidate = mEntries.get(i);
            Entry<T> current = mEntries.get(best);
            if (candidate.priority > current.priority
                    || (candidate.priority == current.priority
                    && candidate.sequence < current.sequence)) {
                best = i;
            }
        }
        return mEntries.remove(best);
    }

    synchronized boolean remove(T value) {
        for (int i = 0; i < mEntries.size(); i++) {
            if (mEntries.get(i).value == value) {
                mEntries.remove(i);
                return true;
            }
        }
        return false;
    }

    synchronized List<T> drain() {
        List<T> values = new ArrayList<>(mEntries.size());
        for (Entry<T> entry : mEntries) {
            values.add(entry.value);
        }
        mEntries.clear();
        return values;
    }

    synchronized int size() {
        return mEntries.size();
    }

    synchronized void close() {
        mClosed = true;
        notifyAll();
    }

    private int lowestPriorityIndex() {
        int lowest = -1;
        for (int i = 0; i < mEntries.size(); i++) {
            if (lowest < 0 || mEntries.get(i).priority < mEntries.get(lowest).priority) {
                lowest = i;
            }
        }
        return lowest;
    }
}
