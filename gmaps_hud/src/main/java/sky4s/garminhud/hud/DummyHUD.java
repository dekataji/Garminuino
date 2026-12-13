package sky4s.garminhud.hud;

import android.content.Intent;
import android.util.Log;

import sky4s.garminhud.eOutAngle;
import sky4s.garminhud.eOutType;
import sky4s.garminhud.eUnits;

public class DummyHUD extends HUDAdapter {
    private static final String TAG = DummyHUD.class.getSimpleName();

    private void log(Object object) {
        Log.i(TAG, object.toString());
    }

    @Override
    public void registerConnectionCallback(ConnectionCallback callback) {
        // The dummy is a placeholder for "no real HUD": it is never connected.
        // Reporting CONNECTED here made the UI claim a live link when Bluetooth
        // permission was missing and no device existed.
        callback.onConnectionStateChange(ConnectionCallback.ConnectionState.DISCONNECTED);
    }

    @Override
    public boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        return false;
    }

    @Override
    public void scanForHud() {
        log("scanForHud");
    }

    @Override
    public int getMaxUpdatesPerSecond() {
        return 1;
    }

    @Override
    public boolean isUpdatable() {
        return true;
    }

    @Override
    public boolean setTime(int nH, int nM, boolean bFlag, boolean bTraffic, boolean bColon, boolean bH) {
        log("Time: " + nH + (bColon ? ":" : " ") + nM + (bH ? "h" : "") + " Flag" + bFlag + " Traffic" + bTraffic);
        return false;
    }

    @Override
    public final boolean setRemainTime(int nH, int nM, boolean bTraffic) {
        log("Time: " + nH + ":" + nM + " " + bTraffic);
        return false;
    }

    @Override
    public boolean clearTime() {
        log("Clear Time");
        return false;
    }

    @Override
    public boolean setDistance(float nDist, eUnits unit) {
        log("Distance: " + nDist + " " + unit);
        return false;
    }

    @Override
    public boolean clearDistance() {
        log("Clear Distance");
        return false;
    }

    @Override
    public boolean setRemainingDistance(float nDist, eUnits unit) {
        log("Remaining distance: " + nDist + " " + unit);
        return false;
    }

    @Override
    public boolean clearRemainingDistance() {
        log("Clear Remaining Distance");
        return false;
    }

    @Override
    public boolean setAlphabet(char a, char b, char c, char d) {
        log("SetAlphabet: " + a + " " + b + " " + c + " " + d);
        return false;
    }

    @Override
    public boolean setDirection(eOutAngle nDir, eOutType nType, eOutAngle nRoundaboutOut) {
        log("SetDirection: " + nDir + ", " + nType + ", " + nRoundaboutOut);
        return false;
    }

    @Override
    public boolean blankDirectionForBlink() {
        log("BlankDirectionForBlink");
        return false;
    }

    @Override
    public boolean setLanes(char nArrow, char nOutline) {
        log("SetLanes: " + nArrow + ", " + nOutline);
        return false;
    }

    @Override
    public boolean setSpeed(int nSpeed, boolean bIcon) {
        log("Speed: " + nSpeed + " " + bIcon);
        return false;
    }

    @Override
    public boolean setSpeedWarning(int nSpeed, int nLimit, boolean bSpeeding, boolean bIcon, boolean bSlash) {
        log("Speed: " + nSpeed + " / " + nLimit + " " + bSpeeding + " " + bIcon + " " + bSlash);
        return false;
    }

    @Override
    public boolean clearSpeedAndWarning() {
        log("Clear Speed & Warning");
        return false;
    }

    @Override
    public boolean setCameraIcon(boolean visible) {
        log("SetCameraIcon: visible: " + visible);
        return false;
    }

    @Override
    public boolean setGpsLabel(boolean visible) {
        log("SetGpsLabel: visible: " + visible);
        return false;
    }

    @Override
    public boolean setAutoBrightness() {
        log("SetAutoBrightness");
        return false;
    }

    @Override
    public boolean setBrightness(int brightness) {
        log("SetBrightness: " + brightness);
        return false;
    }

    @Override
    public void disconnect() {
        log("Disconnect");
    }
}
