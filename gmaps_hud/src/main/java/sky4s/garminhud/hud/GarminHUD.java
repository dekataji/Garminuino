package sky4s.garminhud.hud;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import app.akexorcist.bluetotohspp.library.BluetoothSPP;
import app.akexorcist.bluetotohspp.library.BluetoothState;
import app.akexorcist.bluetotohspp.library.DeviceList;
import sky4s.garminhud.app.HealthState;
import sky4s.garminhud.app.MainActivity;
import sky4s.garminhud.app.NavigationDiagnostics;
import sky4s.garminhud.app.R;
import sky4s.garminhud.eOutAngle;
import sky4s.garminhud.eOutType;
import sky4s.garminhud.eUnits;

/**
 * Created by skyforce on 2018/8/13.
 */

public class GarminHUD extends HUDAdapter {
    //===========================================================================================
    // 不與C++共用的部分
    //===========================================================================================
    private static final String TAG = GarminHUD.class.getSimpleName();
    private static final boolean DEBUG = false;

    private Context mContext;
    private final HudPacketBudget mPacketBudget =
            new HudPacketBudget(System.currentTimeMillis());
    private BluetoothSPP mBt;
    private volatile ConnectionCallback mConnectionCallback;
    private volatile boolean mConnected = false;
    private static final long RECONNECT_DELAY_MS = 3_000L;
    private final Handler mReconnectHandler = new Handler(Looper.getMainLooper());
    private volatile boolean mDisconnectRequested;
    private final Runnable mReconnectRunnable = this::attemptReconnect;

    // One writer thread owns every socket write. Callers get a direct result,
    // but the wait is bounded so a hung Bluetooth link cannot hold the main
    // thread. Pending low/normal packets coalesce by command key.
    private final HudWriterQueue<PacketTask> mWriterQueue = new HudWriterQueue<>(24);
    private final Thread mWriterThread = new Thread(this::writerLoop, "hud-writer");

    private static final class PacketTask {
        final byte[] packet;
        final HudPacketBudget.Priority priority;
        final String key;
        final long queuedAtMs = System.currentTimeMillis();
        final CountDownLatch done = new CountDownLatch(1);
        volatile boolean started;
        volatile boolean cancelled;
        volatile boolean result;

        PacketTask(byte[] packet, HudPacketBudget.Priority priority, String key) {
            this.packet = packet;
            this.priority = priority;
            this.key = key;
        }

        void complete(boolean sent) {
            result = sent;
            done.countDown();
        }
    }
    //===========================================================================================

    public GarminHUD(Context context) {
        if (DEBUG) Log.d(TAG, "Creating GarmingHUD instance");
        mContext = context;
        mWriterThread.setDaemon(true);
        mWriterThread.start();
        mBt = new BluetoothSPP(mContext);
        mBt.setBluetoothConnectionListener(mBluetoothConnectionListener);
        mBt.setAutoConnectionListener(mAutoConnectionListener);
        if (!mBt.isBluetoothAvailable()) {
            Toast.makeText(mContext.getApplicationContext(),
                    mContext.getString(R.string.message_bt_not_available),
                    Toast.LENGTH_SHORT).show();
            return;
        }

        if (!mBt.isBluetoothEnabled()) {
            return;
        }

        if (!mBt.isServiceAvailable()) {
            mBt.setupService();
            mBt.startService(BluetoothState.DEVICE_OTHER);
        }

        // Always prefer the saved MAC address. It is more reliable than name-based discovery and
        // is required for deterministic reconnection after a temporary Bluetooth interruption.
        String bindAddress = getBindAddress();
        if (bindAddress != null) {
            mBt.connect(bindAddress);
        } else {
            String bindName = getBindName();
            if (bindName != null) {
                mBt.autoConnect(bindName);
            }
        }
    }

    @Override
    public void registerConnectionCallback(ConnectionCallback callback) {
        mConnectionCallback = callback;
        if (mConnectionCallback != null) {
            mConnectionCallback.onConnectionStateChange(mConnected ?
                    ConnectionCallback.ConnectionState.CONNECTED :
                    ConnectionCallback.ConnectionState.DISCONNECTED);
        }
    }

    @Override
    public boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == BluetoothState.REQUEST_CONNECT_DEVICE) {
            if (resultCode == Activity.RESULT_OK) {
                mDisconnectRequested = false;
                mBt.connect(data);
            }
            return true;
        } else if (requestCode == BluetoothState.REQUEST_ENABLE_BT) {
            if (resultCode == Activity.RESULT_OK) {
                mBt.setupService();
                mBt.startService(BluetoothState.DEVICE_OTHER);
            } else {
                Toast.makeText(mContext.getApplicationContext(),
                        mContext.getString(R.string.message_bt_not_enabled),
                        Toast.LENGTH_SHORT).show();

            }
            return true;
        }
        return false;
    }

    @Override
    public void scanForHud() {
        if (mBt == null || !mBt.isBluetoothAvailable()) {
            Toast.makeText(mContext.getApplicationContext(),
                    mContext.getString(R.string.message_bt_not_available),
                    Toast.LENGTH_SHORT).show();
            return;
        }

        mBt.setDeviceTarget(BluetoothState.DEVICE_OTHER);
        mBt.setBluetoothConnectionListener(mBluetoothConnectionListener);
        mBt.setAutoConnectionListener(mAutoConnectionListener);
        mDisconnectRequested = false;

        if (mContext instanceof MainActivity) {
            Intent intent = new Intent(mContext.getApplicationContext(), DeviceList.class);
            startActivityForResult(intent, BluetoothState.REQUEST_CONNECT_DEVICE);
        }
    }

    public int getWriterQueueDepth() {
        return mWriterQueue.size();
    }

    public int getWriterQueueCapacity() {
        return 24;
    }

    @Override
    public int getMaxUpdatesPerSecond() {
        return HudPacketBudget.MAX_UPDATES_PER_SECOND;
    }

    @Override
    public boolean isUpdatable() {
        return mPacketBudget.isUpdatable(System.currentTimeMillis());
    }

    private char toDigit(int n) {
        n = n % 10;
        if (n == 0)
            return (char) 10;
        else
            return (char) n;
    }

    private boolean sendPacket(char[] pBuf, int length,
                               HudPacketBudget.Priority priority, String key) {
        byte[] packet = new byte[length];
        for (int x = 0; x < length; x++) {
            packet[x] = (byte) pBuf[x];
        }
        PacketTask task = new PacketTask(packet, priority, key);
        HudWriterQueue.Offer<PacketTask> offer =
                mWriterQueue.offer(task, priorityRank(priority), key);
        if (offer.evicted != null) {
            HealthState.packetCoalesced(SystemClock.elapsedRealtime());
            offer.evicted.complete(false);
        }
        if (offer.result == HudWriterQueue.OfferResult.DROPPED_FULL
                || offer.result == HudWriterQueue.OfferResult.DROPPED_LOWER_PRIORITY) {
            HealthState.queueDrop(SystemClock.elapsedRealtime());
            NavigationDiagnostics.recordPacket(mContext, key, priority.name(),
                    task.queuedAtMs, System.currentTimeMillis(), 0L, false, "queue_drop");
            return false;
        }
        long timeoutMs = priority == HudPacketBudget.Priority.NAVIGATION ? 1000L
                : priority == HudPacketBudget.Priority.BLINK_OFF ? 300L : 250L;
        try {
            if (task.done.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                return task.result;
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        task.cancelled = true;
        mWriterQueue.remove(task);
        HealthState.writeTimeout(SystemClock.elapsedRealtime());
        return false;
    }

    private static int priorityRank(HudPacketBudget.Priority priority) {
        switch (priority) {
            case NAVIGATION:
                return 3;
            case BLINK_OFF:
                return 2;
            case NORMAL:
                return 1;
            case LOW:
            default:
                return 0;
        }
    }

    private void writerLoop() {
        while (true) {
            PacketTask task;
            try {
                HudWriterQueue.Entry<PacketTask> entry = mWriterQueue.take();
                if (entry == null) {
                    return;
                }
                task = entry.value;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
            if (task.cancelled) {
                task.complete(false);
                continue;
            }
            task.started = true;
            long decisionAtMs = System.currentTimeMillis();
            boolean sent = false;
            String reason = "sent";
            if (mBt == null) {
                reason = "no_bluetooth";
            } else if (!mPacketBudget.canSend(task.priority, decisionAtMs)) {
                reason = "budget_drop";
            } else if (MainActivity.IGNORE_BT_DEVICE) {
                mPacketBudget.recordSuccess(decisionAtMs);
                sent = true;
            } else if (!mConnected || !mBt.isServiceAvailable()) {
                reason = "disconnected";
            } else {
                if (DEBUG) Log.d(TAG, "sendPacket: sending packet over BT");
                sent = mBt.send(task.packet, false);
                if (sent) {
                    mPacketBudget.recordSuccess(decisionAtMs);
                } else {
                    reason = "write_failed";
                }
            }
            long writeDoneAtMs = System.currentTimeMillis();
            long elapsedMs = SystemClock.elapsedRealtime();
            if (sent) {
                HealthState.packetSent(
                        task.priority == HudPacketBudget.Priority.NAVIGATION, elapsedMs);
            } else if ("budget_drop".equals(reason)) {
                HealthState.budgetDrop(elapsedMs);
            } else {
                HealthState.writeFailure(reason, elapsedMs);
            }
            NavigationDiagnostics.recordPacket(mContext, task.key, task.priority.name(),
                    task.queuedAtMs, decisionAtMs, writeDoneAtMs, sent, reason);
            task.complete(sent);
        }
    }

    private void failPendingPackets() {
        List<PacketTask> pending = mWriterQueue.drain();
        for (PacketTask task : pending) {
            HealthState.queueDrop(SystemClock.elapsedRealtime());
            task.cancelled = true;
            task.complete(false);
        }
    }

    private boolean sendToHud(char[] pBuf, HudPacketBudget.Priority priority, String key) {
        char[] packet = HudPacketFramer.frame(pBuf);
        return sendPacket(packet, packet.length, priority, key);
    }

    @Override
    public boolean setTime(int nH, int nM, boolean bFlag, boolean bTraffic, boolean bColon, boolean bH) {
        if (DEBUG) Log.d(TAG, "setTime: nH: " + nH +
                ", nM: " + nM +
                ", bFlag: " + bFlag +
                ", bTraffic: " + bTraffic +
                ", bColon: " + bColon +
                ", bH: " + bH);
        char[] arr = {(char) 0x05,
                bTraffic ? (char) 0xff : (char) 0x00,
                toDigit(nH / 10), toDigit(nH), // hour
                bColon ? (char) 0xff : (char) 0x00, // :
                toDigit(nM / 10), toDigit(nM), //minute
                bH ? (char) 0xff : (char) 0x00, // post-fix 'h'
                bFlag ? (char) 0xff : (char) 0x00};
        return sendToHud(arr, HudPacketBudget.Priority.NORMAL, "time");
    }

    @Override
    public boolean setRemainTime(int nH, int nM, boolean bTraffic) {
        final boolean bH = false;
        final boolean bFlag = true;

        boolean noHour = 0 == nH;
        boolean minLessThen10 = noHour && nM < 10;
        char[] arr = {(char) 0x05,
                bTraffic ? (char) 0xff : (char) 0x00,
                noHour ? (char) 0 : toDigit(nH / 10),// hour n_
                noHour ? (char) 0 : toDigit(nH), // hour _n
                noHour ? (char) 0 : (char) 0xff, // :
                minLessThen10 ? (char) 0 : toDigit(nM / 10), //minute n_
                toDigit(nM), //minute _n
                bH ? (char) 0xff : (char) 0x00, // post-fix 'h'
                bFlag ? (char) 0xff : (char) 0x00};
        return sendToHud(arr, HudPacketBudget.Priority.NORMAL, "time");
    }

    @Override
    public boolean clearTime() {
        // Same 9-element layout as setTime(); a shorter packet shifts the fields.
        char[] arr = {(char) 0x05,
                0x00,
                0, 0,
                0x00,
                0, 0,
                0x00,
                0x00};
        return sendToHud(arr, HudPacketBudget.Priority.NORMAL, "time");
    }

    @Override
    public boolean setDistance(float nDist, eUnits unit) {
        int distance = (int) nDist;
        boolean hasDecimal = ((eUnits.Kilometres == unit) || (eUnits.Miles == unit)) && nDist < 10;
        if (hasDecimal) {
            distance = (int) ( nDist * 10.0);
        }
        char[] arr = {(char) 0x03,
                toDigit(distance / 1000), toDigit(distance / 100), toDigit(distance / 10),
                hasDecimal ? (char) 0xff : (char) 0x00, toDigit(distance), (char) unit.value};

        if (arr[1] == 0xa) {
            arr[1] = 0;
            if (arr[2] == 0xa) {
                arr[2] = 0;
                if (arr[3] == 0xa) {
                    arr[3] = 0;
                }
            }
        }
        if (hasDecimal && (  distance / 10) == 0) {
            // Show leding zero for decimals
            arr[3] = 0xa;
        }

        return sendToHud(arr, HudPacketBudget.Priority.NAVIGATION, "distance");
    }

    @Override
    public boolean clearDistance() {
        char[] arr = {(char) 0x03, 0x0, 0x0, 0x0, 0x00, 0, 0};
        return sendToHud(arr, HudPacketBudget.Priority.NAVIGATION, "distance");
    }

    @Override
    public boolean setRemainingDistance(float nDist, eUnits unit) {
        // Not supported by the HUD protocol.
        return false;
    }

    @Override
    public boolean clearRemainingDistance() {
        // Not supported; see setRemainingDistance.
        return false;
    }

    @Override
    public boolean setAlphabet(char a, char b, char c, char d) {
        eUnits unit = eUnits.None;
        final boolean bDecimal = false;
        final boolean bLeadingZero = false;

        char[] arr = {(char) 0x03, a, b, c,
                bDecimal ? (char) 0xff : (char) 0x00, d, (char) unit.value};
        if (!bLeadingZero) {
            if (arr[1] == 0xa) {
                arr[1] = 0;
                if (arr[2] == 0xa) {
                    arr[2] = 0;
                    if (arr[3] == 0xa) {
                        arr[3] = 0;
                    }
                }
            }
        }
        return sendToHud(arr, HudPacketBudget.Priority.NORMAL, "alphabet");
    }

    /*
    eOutType:
    Off(0x00),
    Lane(0x01),
    LongerLane(0x02),
    LeftRoundabout(0x04),
    RightRoundabout(0x08),
    ArrowOnly(0x80);

    eOutAngle:
    SharpRight(0x02),
    Right(0x04),
    EasyRight(0x08),
    Straight(0x10),
    EasyLeft(0x20),
    Left(0x40),
    SharpLeft(0x80),
    LeftDown(0x81),
    RightDown(0x82),
    AsDirection(0x00);
     */

    /*
    byte0:  header 0x01

    byte1:  Line 箭頭長度, eOutAngle
            0x00 Off
            0x01 Lane
            0x02 LongerLane
            0x04 LeftRoundabout
            0x08 RightRoundabout
            0x10 LeftDown*
            0x20 RightDown*
            0x40 RightFlag
            0x80 ArrowOnly

    byte2:  When Roundabout, eOutAngle:nRoundaboutOut or eOutType:nType

    byte3:  When not LeftDown/RightDown, 箭頭方向: eOutAngle
    */

    /**
     * @param nDir           箭頭
     * @param nType          圓環方向
     * @param nRoundaboutOut 圓環out
     */
    @Override
    public boolean setDirection(final eOutAngle nDir, final eOutType nType, final eOutAngle nRoundaboutOut) {
        return sendDirection(nDir, nType, nRoundaboutOut, HudPacketBudget.Priority.NAVIGATION);
    }

    @Override
    public boolean blankDirectionForBlink() {
        // The OFF frame must yield to the arrow ON frame and the distance.
        return sendDirection(eOutAngle.AsDirection, eOutType.ArrowOnly,
                eOutAngle.AsDirection, HudPacketBudget.Priority.BLINK_OFF);
    }

    private boolean sendDirection(final eOutAngle nDir, final eOutType nType,
                                  final eOutAngle nRoundaboutOut,
                                  HudPacketBudget.Priority priority) {
        if (DEBUG) Log.d(TAG, "setDirection: nDir: " + nDir +
                ", nType: " + nType +
                ", nRoundaboutOut: " + nRoundaboutOut);
        char[] arr = {(char) 0x01,
                (nDir == eOutAngle.LeftDown) ? (char) 0x10 : ((nDir == eOutAngle.RightDown) ? (char) 0x20 : (char) nType.value),
                (nType == eOutType.RightRoundabout || nType == eOutType.LeftRoundabout) ?
                        ((char) ((nRoundaboutOut == eOutAngle.AsDirection) ? nDir.value : nRoundaboutOut.value)) : (char) 0x00,
                (nDir == eOutAngle.LeftDown || nDir == eOutAngle.RightDown) ? (char) 0x00 : (char) nDir.value};
        return sendToHud(arr, priority, "direction");
    }

    @Override
    public boolean setLanes(char nArrow, char nOutline) {
        char[] arr = {0x02, nOutline, nArrow};
        return sendToHud(arr, HudPacketBudget.Priority.NORMAL, "lanes");
    }

    @Override
    public boolean setSpeed(int nSpeed, boolean bIcon) {
        final boolean bSlash = false;
        final boolean bSpeeding = false;

        char hundredsDigit, tensDigit, onesDigit;
        if (nSpeed < 10) {
            // Delete leading zeros
            hundredsDigit = (char) 0x00;
            tensDigit = (char) 0x00;
        } else {
            hundredsDigit = (char) ((nSpeed / 100) % 10);
            tensDigit = toDigit(nSpeed / 10);
        }
        onesDigit = toDigit(nSpeed);

        char[] arr = {(char) 0x06,
                (char) 0x00, (char) 0x00, (char) 0x00, bSlash ? (char) 0xff : (char) 0x00,
                hundredsDigit, tensDigit, onesDigit, bSpeeding ? (char) 0xff : (char) 0x00,
                bIcon ? (char) 0xff : (char) 0x00};

        return sendToHud(arr, HudPacketBudget.Priority.LOW, "speed");
    }

    @Override
    public boolean setSpeedWarning(int nSpeed, int nLimit, boolean bSpeeding, boolean bIcon, boolean bSlash) {
        char[] arr = {(char) 0x06,
                (char) ((nSpeed / 100) % 10), toDigit(nSpeed / 10), toDigit(nSpeed), bSlash ? (char) 0xff : (char) 0x00,
                (char) ((nLimit / 100) % 10), toDigit(nLimit / 10), toDigit(nLimit), bSpeeding ? (char) 0xff : (char) 0x00,
                bIcon ? (char) 0xff : (char) 0x00};

        return sendToHud(arr, HudPacketBudget.Priority.LOW, "speed");
    }

    @Override
    public boolean clearSpeedAndWarning() {
        char[] arr = {(char) 0x06,
                (char) 0x00, (char) 0x00, (char) 0x00, (char) 0x00,
                (char) 0x00, (char) 0x00, (char) 0x00, (char) 0x00,
                (char) 0x00};
        return sendToHud(arr, HudPacketBudget.Priority.LOW, "speed");
    }

    @Override
    public boolean setCameraIcon(boolean visible) {
        char[] arr = {0x04, (char) (visible ? 1 : 0)};
        return sendToHud(arr, HudPacketBudget.Priority.LOW, "camera");
    }

    @Override
    public boolean setGpsLabel(boolean visible) {
        char[] arr = {0x07, (char) (visible ? 1 : 0)};
        return sendToHud(arr, HudPacketBudget.Priority.LOW, "gps");
    }

    @Override
    public boolean setAutoBrightness() {
        char[] autoBrightnessCommand = {0x10, 0x7B, 0x0E, 0x08, 0x00, 0x00, 0x00, 0x56, 0x15, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02, 0x10, 0x03};
        return sendPacket(autoBrightnessCommand, autoBrightnessCommand.length,
                HudPacketBudget.Priority.LOW, "brightness");
    }

    @Override
    public boolean setBrightness(int brightness) {
        char[] packet = HudPacketFramer.brightnessFrame(brightness);
        return sendPacket(packet, packet.length, HudPacketBudget.Priority.LOW, "brightness");
    }

    @Override
    public void disconnect() {
        if (DEBUG) Log.d(TAG, "disconnect()");
        boolean wasConnected = mConnected;
        mDisconnectRequested = true;
        mConnected = false;
        failPendingPackets();
        mReconnectHandler.removeCallbacks(mReconnectRunnable);
        mBt.stopAutoConnect();
        mBt.stopService();
        if (wasConnected && mConnectionCallback != null) {
            mConnectionCallback.onConnectionStateChange(
                    ConnectionCallback.ConnectionState.DISCONNECTED);
        }
    }

    private void prepareDirectReconnect() {
        if (mBt == null) return;
        // BluetoothSPP's legacy auto-connect rebuilds its callback from inside the disconnect
        // callback, which can leave the callback chain recursive. Switch to the last known MAC
        // address for deterministic reconnects after the first successful pairing.
        mBt.stopAutoConnect();
        mBt.setDeviceTarget(BluetoothState.DEVICE_OTHER);
        mBt.setBluetoothConnectionListener(mBluetoothConnectionListener);
        mBt.setAutoConnectionListener(mAutoConnectionListener);
    }

    private void scheduleReconnect() {
        if (mDisconnectRequested || mConnected) return;
        mReconnectHandler.removeCallbacks(mReconnectRunnable);
        mReconnectHandler.postDelayed(mReconnectRunnable, RECONNECT_DELAY_MS);
    }

    private void attemptReconnect() {
        if (mDisconnectRequested || mConnected || mBt == null) return;
        if (!mBt.isBluetoothAvailable() || !mBt.isBluetoothEnabled()) {
            scheduleReconnect();
            return;
        }

        String address = getBindAddress();
        if (address == null) {
            String name = getBindName();
            if (name != null) {
                HealthState.reconnectAttempt(SystemClock.elapsedRealtime());
                mBt.autoConnect(name);
                // autoConnect() never calls back when no paired device matches
                // the name; keep a fallback attempt scheduled. attemptReconnect()
                // is a no-op once mConnected, so this stops on success.
                scheduleReconnect();
            }
            // Nothing saved at all: pairing is a user action, do not poll forever.
            return;
        }

        try {
            if (!mBt.isServiceAvailable()) {
                mBt.setupService();
                mBt.startService(BluetoothState.DEVICE_OTHER);
            }
            HealthState.reconnectAttempt(SystemClock.elapsedRealtime());
            Log.i(TAG, "Reconnecting to saved HUD");
            mBt.connect(address);
        } catch (RuntimeException exception) {
            Log.w(TAG, "HUD reconnect attempt failed", exception);
            scheduleReconnect();
        }
    }

    private String getBindName() {
        SharedPreferences sharedPrefs = getMainActivitySharedPreferences();
        return sharedPrefs.getString(mContext.getString(R.string.bt_bind_name_key), null);
    }

    private String getBindAddress() {
        SharedPreferences sharedPrefs = getMainActivitySharedPreferences();
        return sharedPrefs.getString(mContext.getString(R.string.bt_bind_address_key), null);
    }

    private void saveConnectedDevice() {
        // Preferences are stored using Activity.getPreferences
        // which uses the classname as the preferences name
        SharedPreferences sharedPrefs = getMainActivitySharedPreferences();

        String connectedDeviceName = mBt.getConnectedDeviceName();
        SharedPreferences.Editor editor = sharedPrefs.edit();
        editor.putString(mContext.getString(R.string.bt_bind_name_key), connectedDeviceName);

        String connectedDeviceAddress = mBt.getConnectedDeviceAddress();
        editor.putString(mContext.getString(R.string.bt_bind_address_key), connectedDeviceAddress);

        editor.commit();
    }

    private SharedPreferences getMainActivitySharedPreferences() {
        return mContext.getSharedPreferences(
                MainActivity.class.getSimpleName(), Context.MODE_PRIVATE);
    }

    private void startActivityForResult(Intent intent, int requestCode) {
        // HACK: Convert mContext to MainActivity to handle outgoing startActivityForResult calls
        ((MainActivity) mContext).startActivityForResult(intent, requestCode);
    }

    private BluetoothSPP.BluetoothConnectionListener mBluetoothConnectionListener = new BluetoothSPP.BluetoothConnectionListener() {
        @Override
        public void onDeviceConnected(String name, String address) {
            if (DEBUG) Log.d(TAG, "onDeviceConnected: name: " + name + ", address: " + address);
            mReconnectHandler.removeCallbacks(mReconnectRunnable);
            mDisconnectRequested = false;
            mConnected = true;
            saveConnectedDevice();
            if (mConnectionCallback != null) {
                mConnectionCallback.onConnectionStateChange(ConnectionCallback.ConnectionState.CONNECTED);
            }
        }

        @Override
        public void onDeviceDisconnected() {
            if (DEBUG) Log.d(TAG, "onDeviceDisconnected()");
            disconnectBluetooth(ConnectionCallback.ConnectionState.DISCONNECTED);
        }

        @Override
        public void onDeviceConnectionFailed() {
            if (DEBUG) Log.d(TAG, "onDeviceConnectionFailed");
            disconnectBluetooth(ConnectionCallback.ConnectionState.FAILED);
        }

        private void disconnectBluetooth(ConnectionCallback.ConnectionState state) {
            mConnected = false;
            failPendingPackets();
            if (mConnectionCallback != null) {
                mConnectionCallback.onConnectionStateChange(state);
            }
            if (!mDisconnectRequested) {
                prepareDirectReconnect();
                scheduleReconnect();
            }
        }
    };

    private BluetoothSPP.AutoConnectionListener mAutoConnectionListener = new BluetoothSPP.AutoConnectionListener() {
        @Override
        public void onAutoConnectionStarted() {
            // unused
        }

        @Override
        public void onNewConnection(String name, String address) {
            // unused
        }
    };
}
