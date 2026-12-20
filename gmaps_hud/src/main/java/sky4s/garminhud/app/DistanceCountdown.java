package sky4s.garminhud.app;

/**
 * Estimates distance-to-turn after the navigation notification stops
 * carrying a parseable distance near the turn (observed under 50 m).
 * The decay rate comes from the last two distinct distance samples, so
 * no GPS speed is needed. Estimates round to the nearest 10 m, never
 * rise, and expire so a stale value cannot outlive the maneuver.
 */
final class DistanceCountdown {
    static final float MAX_ESTIMATE_METRES = 150f;
    static final long MAX_AGE_MS = 20_000L;
    private static final float MAX_RATE_MPS = 30f;

    private float mPrevMetres = -1f;
    private long mPrevAtMs;
    private float mLastMetres = -1f;
    private long mLastAtMs;

    synchronized void record(float metres, long nowMs) {
        if (metres < 0f) {
            return;
        }
        if (mLastMetres >= 0f && metres > mLastMetres + 20f) {
            // Distance jumped up: a new maneuver leg. Old rate is invalid.
            mPrevMetres = -1f;
        } else if (mLastMetres >= 0f && metres != mLastMetres) {
            mPrevMetres = mLastMetres;
            mPrevAtMs = mLastAtMs;
        }
        if (metres != mLastMetres || mLastMetres < 0f) {
            mLastMetres = metres;
            mLastAtMs = nowMs;
        }
    }

    /** Estimated metres to turn, or -1 when no estimate is safe. */
    synchronized float estimate(long nowMs) {
        if (mLastMetres < 0f || mLastMetres > MAX_ESTIMATE_METRES) {
            return -1f;
        }
        long ageMs = nowMs - mLastAtMs;
        if (ageMs < 0 || ageMs > MAX_AGE_MS) {
            return -1f;
        }
        float rate = rateMps();
        if (rate <= 0f) {
            return -1f;
        }
        float metres = mLastMetres - rate * (ageMs / 1000f);
        if (metres <= 0f) {
            return 0f;
        }
        return Math.round(metres / 10f) * 10f;
    }

    synchronized void reset() {
        mPrevMetres = -1f;
        mLastMetres = -1f;
    }

    private float rateMps() {
        if (mPrevMetres < 0f || mLastAtMs <= mPrevAtMs) {
            return -1f;
        }
        float rate = (mPrevMetres - mLastMetres) / ((mLastAtMs - mPrevAtMs) / 1000f);
        if (rate <= 0f) {
            return -1f;
        }
        return Math.min(rate, MAX_RATE_MPS);
    }
}
