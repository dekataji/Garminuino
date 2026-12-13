package sky4s.garminhud.hud;

import android.content.Intent;

import sky4s.garminhud.eOutAngle;
import sky4s.garminhud.eOutType;
import sky4s.garminhud.eUnits;

public interface HUDInterface {
    interface ConnectionCallback {
        enum ConnectionState {
            CONNECTED,
            DISCONNECTED,
            FAILED,
        }

        void onConnectionStateChange(ConnectionState state);
    }

    void registerConnectionCallback(ConnectionCallback callback);

    boolean handleActivityResult(int requestCode, int resultCode, Intent data);

    void scanForHud();

    int getMaxUpdatesPerSecond();

    boolean isUpdatable();

    // Every send method returns its own result. True means the packet was
    // written to the Bluetooth socket. There is no shared result field:
    // callers run on many threads and must not read each other's result.

    boolean setTime(int nH, int nM, boolean bFlag, boolean bTraffic, boolean bColon, boolean bH);

    boolean setCurrentTime(int nH, int nM);

    boolean setRemainTime(int nH, int nM, boolean bTraffic);

    boolean clearTime();

    boolean setDistance(float nDist, eUnits unit);

    boolean clearDistance();

    boolean setRemainingDistance(float nDist, eUnits unit);

    boolean clearRemainingDistance();

    boolean setAlphabet(char a, char b, char c, char d);

    boolean setDirection(eOutAngle nDir);

    boolean setDirection(final eOutAngle nDir, final eOutType nType, final eOutAngle nRoundaboutOut);

    /** Blank the arrow for one blink OFF frame, at blink priority. */
    boolean blankDirectionForBlink();

    boolean setLanes(char nArrow, char nOutline);

    boolean setSpeed(int nSpeed, boolean bIcon);

    boolean setSpeedWarning(int nSpeed, int nLimit, boolean bSpeeding, boolean bIcon, boolean bSlash);

    boolean clearSpeedAndWarning();

    boolean setCameraIcon(boolean visible);

    boolean setGpsLabel(boolean visible);

    boolean setAutoBrightness();

    boolean setBrightness(int brightness);

    void disconnect();
}