package sky4s.garminhud.app.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OsmRoadDataProviderTest {
    @Test
    public void parsesMaxspeedValues() {
        assertEquals(Integer.valueOf(50), OsmRoadDataProvider.parseMaxspeed("50"));
        assertEquals(Integer.valueOf(48), OsmRoadDataProvider.parseMaxspeed("30 mph"));
        assertNull(OsmRoadDataProvider.parseMaxspeed("signals"));
        assertNull(OsmRoadDataProvider.parseMaxspeed("none"));
        assertNull(OsmRoadDataProvider.parseMaxspeed(null));
    }

    @Test
    public void bearingNorthAndEast() {
        assertEquals(0.0, OsmRoadDataProvider.bearingDeg(0, 0, 1, 0), 0.01);
        assertEquals(90.0, OsmRoadDataProvider.bearingDeg(0, 0, 0, 1), 0.01);
    }

    @Test
    public void cameraBehindIsNotAhead() {
        // Travelling north (bearing 0), a camera to the south is behind.
        assertFalse(OsmRoadDataProvider.isAhead(0, 0, -0.001, 0, 0));
        assertTrue(OsmRoadDataProvider.isAhead(0, 0, 0.001, 0, 0));
        // Unknown bearing keeps the old any-direction behaviour.
        assertTrue(OsmRoadDataProvider.isAhead(0, 0, -0.001, 0, Double.NaN));
    }

    @Test
    public void distanceToSegmentOnAndOffLine() {
        assertEquals(0.0,
                OsmRoadDataProvider.distanceToSegmentM(0, 0.0005, 0, 0, 0, 0.001),
                1.0);
        // 0.001 deg latitude north of the segment is ~110 m away.
        double distance = OsmRoadDataProvider.distanceToSegmentM(
                0.001, 0.0005, 0, 0, 0, 0.001);
        assertTrue(distance > 100.0 && distance < 120.0);
    }
}
