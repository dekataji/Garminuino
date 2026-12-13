package sky4s.garminhud.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class DiagnosticsPolicyTest {
    @Test
    public void writerQueueIsBounded() {
        assertTrue(DiagnosticsPolicy.shouldAccept(63));
        assertFalse(DiagnosticsPolicy.shouldAccept(64));
    }

    @Test
    public void pruneOldAndExcessSessionsButNeverCurrent() {
        long now = 100L * 24L * 60L * 60L * 1000L;
        List<DiagnosticsPolicy.SessionInfo> sessions = new ArrayList<>();
        sessions.add(new DiagnosticsPolicy.SessionInfo("current", 1L, 1L, true));
        for (int i = 0; i < 12; i++) {
            sessions.add(new DiagnosticsPolicy.SessionInfo(
                    "s" + i, now - i * 1000L, 1L, false));
        }
        List<String> prune = DiagnosticsPolicy.sessionsToPrune(sessions, now);
        assertFalse(prune.contains("current"));
        assertEquals(2, prune.size());
    }

    @Test
    public void exportUsesLatestThreeSessions() {
        List<DiagnosticsPolicy.SessionInfo> sessions = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sessions.add(new DiagnosticsPolicy.SessionInfo("s" + i, i, 1L, false));
        }
        assertEquals(java.util.Arrays.asList("s5", "s4", "s3"),
                DiagnosticsPolicy.sessionsToExport(sessions));
    }
}
