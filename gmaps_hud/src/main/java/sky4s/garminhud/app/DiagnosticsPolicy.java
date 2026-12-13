package sky4s.garminhud.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pure retention rules for opt-in navigation diagnostics. */
final class DiagnosticsPolicy {
    static final int WRITER_QUEUE_CAPACITY = 64;
    static final int MAX_SESSIONS = 10;
    static final int EXPORT_SESSIONS = 3;
    static final long MAX_AGE_MS = 14L * 24L * 60L * 60L * 1000L;
    static final long MAX_TOTAL_BYTES = 50L * 1024L * 1024L;
    static final long MAX_SESSION_BYTES = 20L * 1024L * 1024L;
    static final int MAX_ICONS_PER_SESSION = 200;

    static final class SessionInfo {
        final String name;
        final long modifiedMs;
        final long bytes;
        final boolean current;

        SessionInfo(String name, long modifiedMs, long bytes, boolean current) {
            this.name = name;
            this.modifiedMs = modifiedMs;
            this.bytes = bytes;
            this.current = current;
        }
    }

    private DiagnosticsPolicy() {
    }

    static boolean shouldAccept(int queueSize) {
        return queueSize < WRITER_QUEUE_CAPACITY;
    }

    /** Returns session names to delete. The current session is never selected. */
    static List<String> sessionsToPrune(List<SessionInfo> sessions, long nowMs) {
        List<SessionInfo> sorted = new ArrayList<>(sessions);
        sorted.sort(Comparator.comparingLong((SessionInfo s) -> s.modifiedMs).reversed());
        List<String> prune = new ArrayList<>();
        long keptBytes = 0L;
        int kept = 0;
        for (SessionInfo session : sorted) {
            boolean tooOld = nowMs - session.modifiedMs > MAX_AGE_MS;
            boolean overCount = kept >= MAX_SESSIONS;
            boolean overBytes = keptBytes + session.bytes > MAX_TOTAL_BYTES;
            if (!session.current && (tooOld || overCount || overBytes)) {
                prune.add(session.name);
            } else {
                kept++;
                keptBytes += session.bytes;
            }
        }
        return prune;
    }

    static List<String> sessionsToExport(List<SessionInfo> sessions) {
        List<SessionInfo> sorted = new ArrayList<>(sessions);
        sorted.sort(Comparator.comparingLong((SessionInfo s) -> s.modifiedMs).reversed());
        List<String> names = new ArrayList<>();
        for (SessionInfo session : sorted) {
            if (names.size() >= EXPORT_SESSIONS) {
                break;
            }
            names.add(session.name);
        }
        return names;
    }
}
