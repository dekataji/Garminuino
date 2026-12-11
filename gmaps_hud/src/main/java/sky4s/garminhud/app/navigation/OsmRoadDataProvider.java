package sky4s.garminhud.app.navigation;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OpenStreetMap speed-limit and speed-camera data via the public Overpass API.
 *
 * <p>Singleton; queries run on a single background thread. Requests are throttled to at
 * most one every {@link #MIN_QUERY_INTERVAL_MS} and only after the device moved at
 * least {@link #MIN_QUERY_DISTANCE_M} since the previous query. The last successful
 * result is cached and returned for throttled calls. No API key is required.</p>
 *
 * <p>Network failures never throw: the callback receives the cached data (or null on a
 * very first failure) and the caller keeps its last known values.</p>
 */
public final class OsmRoadDataProvider {
    private static final String TAG = OsmRoadDataProvider.class.getSimpleName();
    private static final String OVERPASS_URL = "https://overpass-api.de/api/interpreter";
    private static final long MIN_QUERY_INTERVAL_MS = 30_000L;
    private static final float MIN_QUERY_DISTANCE_M = 100f;
    private static final double CAMERA_RADIUS_M = 500.0;
    private static final Pattern LEADING_NUMBER = Pattern.compile("^(\\d+(?:\\.\\d+)?)");

    /** Road data for one query point. */
    public static final class RoadData {
        /** Speed limit in km/h, or null when OSM knows none nearby. */
        public final Integer speedLimitKmh;
        /** True when an OSM speed_camera node is within {@link #CAMERA_RADIUS_M}. */
        public final boolean speedCameraAhead;
        /**
         * When this data was actually fetched from Overpass (wall clock ms).
         * Cached re-deliveries keep the original stamp, so consumers can age
         * the data from the fetch, not from the last re-delivery.
         */
        public final long fetchedAtMs;

        RoadData(Integer speedLimitKmh, boolean speedCameraAhead) {
            this(speedLimitKmh, speedCameraAhead, System.currentTimeMillis());
        }

        RoadData(Integer speedLimitKmh, boolean speedCameraAhead, long fetchedAtMs) {
            this.speedLimitKmh = speedLimitKmh;
            this.speedCameraAhead = speedCameraAhead;
            this.fetchedAtMs = fetchedAtMs;
        }
    }

    public interface Callback {
        /**
         * Invoked on the provider's background thread for fresh fetches, and
         * synchronously on the caller's thread for throttled (cached) results.
         * Implementations must be thread-safe and cheap.
         */
        void onRoadData(RoadData data);
    }

    private static final OsmRoadDataProvider INSTANCE = new OsmRoadDataProvider();

    public static OsmRoadDataProvider getInstance() {
        return INSTANCE;
    }

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Object mLock = new Object();
    private long mLastQueryAt = 0L;
    private double mLastQueryLat = Double.NaN;
    private double mLastQueryLon = Double.NaN;
    private boolean mQueryInFlight = false;
    private RoadData mCached;

    private OsmRoadDataProvider() {
    }

    /**
     * Requests road data for the given position. Throttled calls receive the cached
     * result (possibly null) without a network request.
     */
    public void query(double lat, double lon, Callback callback) {
        query(lat, lon, Double.NaN, callback);
    }

    /**
     * Requests road data for the given position, with the device's bearing
     * (degrees, NaN when unknown) so speed cameras behind the direction of
     * travel are not reported as ahead.
     */
    public void query(double lat, double lon, double bearingDeg, Callback callback) {
        boolean shouldFetch;
        RoadData cached;
        synchronized (mLock) {
            cached = mCached;
            long now = System.currentTimeMillis();
            boolean moved = Double.isNaN(mLastQueryLat)
                    || haversineM(mLastQueryLat, mLastQueryLon, lat, lon) >= MIN_QUERY_DISTANCE_M;
            shouldFetch = !mQueryInFlight && moved
                    && now - mLastQueryAt >= MIN_QUERY_INTERVAL_MS;
            if (shouldFetch) {
                mQueryInFlight = true;
                mLastQueryAt = now;
                mLastQueryLat = lat;
                mLastQueryLon = lon;
            }
        }
        if (shouldFetch) {
            mExecutor.execute(() -> fetch(lat, lon, bearingDeg, callback));
        } else if (callback != null) {
            callback.onRoadData(cached);
        }
    }

    private void fetch(double lat, double lon, double bearingDeg, Callback callback) {
        RoadData result = null;
        HttpURLConnection connection = null;
        try {
            String query = "[out:json];"
                    + "(way(around:60," + lat + "," + lon + ")[maxspeed];"
                    + "node(around:600," + lat + "," + lon + ")[highway=speed_camera];);"
                    + "out geom;";
            URL url = new URL(OVERPASS_URL + "?data=" + URLEncoder.encode(query, "UTF-8"));
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setRequestProperty("User-Agent", "Garminuino/1.0 (OSM speed limit lookup)");
            if (connection.getResponseCode() == HttpURLConnection.HTTP_OK) {
                StringBuilder body = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                    String line;
                    // Cap the body: a hostile or broken endpoint must not be
                    // able to grow memory without bound.
                    while (body.length() < 512_000 && (line = reader.readLine()) != null) {
                        body.append(line);
                    }
                }
                result = parse(new JSONObject(body.toString()), lat, lon, bearingDeg);
            } else {
                Log.w(TAG, "Overpass HTTP " + connection.getResponseCode());
            }
        } catch (Exception e) {
            Log.w(TAG, "Overpass query failed", e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        RoadData toDeliver;
        synchronized (mLock) {
            mQueryInFlight = false;
            if (result != null) {
                mCached = result;
            }
            toDeliver = mCached;
        }
        if (callback != null) {
            callback.onRoadData(toDeliver);
        }
    }

    private RoadData parse(JSONObject root, double lat, double lon, double bearingDeg) {
        Integer limit = null;
        double bestWayDistanceM = Double.MAX_VALUE;
        boolean camera = false;
        JSONArray elements = root.optJSONArray("elements");
        if (elements == null) {
            return new RoadData(null, false);
        }
        for (int i = 0; i < elements.length(); i++) {
            JSONObject element = elements.optJSONObject(i);
            if (element == null) {
                continue;
            }
            JSONObject tags = element.optJSONObject("tags");
            if (tags == null) {
                continue;
            }
            if ("speed_camera".equals(tags.optString("highway"))) {
                double elLat = element.optDouble("lat", Double.NaN);
                double elLon = element.optDouble("lon", Double.NaN);
                if (!Double.isNaN(elLat) && !Double.isNaN(elLon)
                        && haversineM(lat, lon, elLat, elLon) <= CAMERA_RADIUS_M
                        && isAhead(lat, lon, elLat, elLon, bearingDeg)) {
                    camera = true;
                }
                continue;
            }
            Integer parsed = parseMaxspeed(tags.optString("maxspeed", null));
            if (parsed == null) {
                continue;
            }
            // The limit of the NEAREST way wins. Taking the minimum of every
            // way in the radius systematically under-reports the limit (a
            // 30 km/h service road next to an 80 km/h main road), which fed
            // false overspeed warnings.
            double distance = wayDistanceM(element, lat, lon);
            if (limit == null || distance < bestWayDistanceM
                    || (distance == bestWayDistanceM && parsed < limit)) {
                limit = parsed;
                bestWayDistanceM = distance;
            }
        }
        return new RoadData(limit, camera);
    }

    /** Minimum distance from the query point to a way's geometry, in metres. */
    private static double wayDistanceM(JSONObject way, double lat, double lon) {
        JSONArray geometry = way.optJSONArray("geometry");
        if (geometry == null || geometry.length() == 0) {
            // No geometry returned: treat as far away so a way with geometry
            // always beats it, but it can still win when it is the only way.
            return Double.MAX_VALUE;
        }
        double best = Double.MAX_VALUE;
        double prevLat = Double.NaN, prevLon = Double.NaN;
        for (int i = 0; i < geometry.length(); i++) {
            JSONObject point = geometry.optJSONObject(i);
            if (point == null) {
                continue;
            }
            double pLat = point.optDouble("lat", Double.NaN);
            double pLon = point.optDouble("lon", Double.NaN);
            if (Double.isNaN(pLat) || Double.isNaN(pLon)) {
                continue;
            }
            best = Math.min(best, haversineM(lat, lon, pLat, pLon));
            if (!Double.isNaN(prevLat)) {
                best = Math.min(best, distanceToSegmentM(lat, lon, prevLat, prevLon, pLat, pLon));
            }
            prevLat = pLat;
            prevLon = pLon;
        }
        return best;
    }

    /** Distance from a point to a segment, equirectangular approximation. */
    static double distanceToSegmentM(double lat, double lon,
                                     double lat1, double lon1, double lat2, double lon2) {
        double kx = 111_320.0 * Math.cos(Math.toRadians(lat));
        double ky = 110_540.0;
        double px = lon * kx, py = lat * ky;
        double ax = lon1 * kx, ay = lat1 * ky;
        double bx = lon2 * kx, by = lat2 * ky;
        double dx = bx - ax, dy = by - ay;
        double lengthSq = dx * dx + dy * dy;
        double t = lengthSq == 0 ? 0 : ((px - ax) * dx + (py - ay) * dy) / lengthSq;
        t = Math.max(0, Math.min(1, t));
        double cx = ax + t * dx, cy = ay + t * dy;
        return Math.hypot(px - cx, py - cy);
    }

    /** Initial bearing from point 1 to point 2, degrees in [0, 360). */
    static double bearingDeg(double lat1, double lon1, double lat2, double lon2) {
        double dLon = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dLon) * Math.cos(Math.toRadians(lat2));
        double x = Math.cos(Math.toRadians(lat1)) * Math.sin(Math.toRadians(lat2))
                - Math.sin(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    /** True when the target lies within a +/-60 degree cone of the bearing. */
    static boolean isAhead(double lat, double lon, double targetLat, double targetLon,
                           double bearingDeg) {
        if (Double.isNaN(bearingDeg)) {
            return true;
        }
        double diff = Math.abs(bearingDeg(lat, lon, targetLat, targetLon) - bearingDeg) % 360.0;
        if (diff > 180.0) {
            diff = 360.0 - diff;
        }
        return diff <= 60.0;
    }

    /**
     * Parses an OSM maxspeed tag to km/h. Takes the leading number, converts mph,
     * and returns null for non-numeric values like "signals" or "none".
     */
    static Integer parseMaxspeed(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        Matcher matcher = LEADING_NUMBER.matcher(value);
        if (!matcher.find()) {
            return null;
        }
        double number;
        try {
            number = Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (value.contains("mph")) {
            number *= 1.60934;
        }
        int kmh = (int) Math.round(number);
        return kmh > 0 && kmh <= 200 ? kmh : null;
    }

    private static double haversineM(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * 6371000.0 * Math.asin(Math.sqrt(a));
    }
}
