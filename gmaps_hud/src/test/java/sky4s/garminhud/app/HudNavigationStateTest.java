package sky4s.garminhud.app;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

public class HudNavigationStateTest {
    @After
    public void clearState() {
        HudNavigationState.clearAutoMapaSpeedLimit();
        HudNavigationState.clearOsmSpeedLimit();
        HudNavigationState.clearSpeedCamera();
    }

    @Test
    public void returnsRecentAutoMapaSpeedLimit() {
        HudNavigationState.setAutoMapaSpeedLimit(80);

        assertEquals(80, HudNavigationState.getFreshAutoMapaSpeedLimit());
    }

    @Test
    public void osmLimitAgesFromFetchTimeNotRedelivery() {
        long fetchedAt = System.currentTimeMillis() - 61_000L;
        HudNavigationState.setOsmSpeedLimit(80, fetchedAt);

        // Fetched 61 s ago: outside the 60 s freshness window even though it
        // was delivered just now (the provider re-delivers its cache per tick).
        assertEquals(-1, HudNavigationState.getFreshOsmSpeedLimit());
    }

    @Test
    public void cachedRedeliveryWithSameStampDoesNotOverwrite() {
        long fetchedAt = System.currentTimeMillis();
        HudNavigationState.setOsmSpeedLimit(80, fetchedAt);
        HudNavigationState.setOsmSpeedLimit(30, fetchedAt);

        assertEquals(80, HudNavigationState.getFreshOsmSpeedLimit(fetchedAt + 1_000L));
    }

    @Test
    public void speedCameraAgesFromFetchTime() {
        long fetchedAt = System.currentTimeMillis() - 61_000L;
        HudNavigationState.setSpeedCameraAhead(true, fetchedAt);

        assertEquals(false, HudNavigationState.isFreshSpeedCameraAhead());
    }

    @Test
    public void clearRemovesAutoMapaSpeedLimit() {
        HudNavigationState.setAutoMapaSpeedLimit(100);
        HudNavigationState.clearAutoMapaSpeedLimit();

        assertEquals(-1, HudNavigationState.getFreshAutoMapaSpeedLimit());
    }
}
