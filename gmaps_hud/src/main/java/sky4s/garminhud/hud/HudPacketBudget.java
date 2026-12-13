package sky4s.garminhud.hud;

/**
 * Fixed-window packet budget with reserved navigation capacity.
 *
 * <p>The HUD accepts six packets each second. Low traffic (speed, camera,
 * brightness) can use two slots. Normal traffic (time, lanes, text) can use
 * three. A blink OFF frame can use four. The last two slots always stay free
 * for the navigation arrow and the distance. A check does not consume a
 * slot. The caller records a slot only after a successful socket write, so
 * a disconnected or failed write costs nothing.</p>
 */
final class HudPacketBudget {
    enum Priority {
        LOW(2),
        NORMAL(3),
        BLINK_OFF(4),
        NAVIGATION(6);

        final int limit;

        Priority(int limit) {
            this.limit = limit;
        }
    }

    static final int MAX_UPDATES_PER_SECOND = 6;
    private static final long WINDOW_MS = 1_000L;

    private int mUpdateCount;
    private long mWindowStartedAtMs;

    HudPacketBudget(long nowMs) {
        mWindowStartedAtMs = nowMs;
    }

    synchronized boolean canSend(Priority priority, long nowMs) {
        resetExpiredWindow(nowMs);
        return mUpdateCount < priority.limit;
    }

    synchronized boolean isUpdatable(long nowMs) {
        return canSend(Priority.NAVIGATION, nowMs);
    }

    synchronized void recordSuccess(long nowMs) {
        resetExpiredWindow(nowMs);
        if (mUpdateCount < MAX_UPDATES_PER_SECOND) {
            mUpdateCount++;
        }
    }

    private void resetExpiredWindow(long nowMs) {
        if (nowMs - mWindowStartedAtMs > WINDOW_MS) {
            mWindowStartedAtMs = nowMs;
            mUpdateCount = 0;
        }
    }
}
