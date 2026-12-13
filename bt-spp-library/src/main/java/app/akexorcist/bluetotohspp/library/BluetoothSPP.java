/*
 * Copyright (C) 2014 Akexorcist
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.akexorcist.bluetotohspp.library;

import java.util.ArrayList;
import java.util.Set;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.widget.Toast;

@SuppressLint("NewApi")
public class BluetoothSPP {
    // Listener for Bluetooth Status & Connection
    private BluetoothStateListener mBluetoothStateListener = null;
    private OnDataReceivedListener mDataReceivedListener = null;
    private BluetoothConnectionListener mBluetoothConnectionListener = null;
    private AutoConnectionListener mAutoConnectionListener = null;
    
    // Context from activity which call this class
    private Context mContext;
    
    // Local Bluetooth adapter
    private BluetoothAdapter mBluetoothAdapter = null;

    // Member object for the chat services
    private BluetoothService mChatService = null;
    
    // Name and Address of the connected device
    private String mDeviceName = null;
    private String mDeviceAddress = null;

    private boolean isAutoConnecting = false;
    private boolean isAutoConnectionEnabled = false;
    private boolean isConnected = false;
    private boolean isConnecting = false;
    private boolean isServiceRunning = false;
    
    private String keyword = "";
    private boolean isAndroid = BluetoothState.DEVICE_ANDROID;

    // This is where we store the callback if AutoConnection is enabled
    private BluetoothConnectionListener mBluetoothConnectionListenerSecondary = null;
    private int c = 0;
    
    public BluetoothSPP(Context context) {
        mContext = context;
        mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
    }
    
    public interface BluetoothStateListener {
        public void onServiceStateChanged(int state);
    }
    
    public interface OnDataReceivedListener {
        public void onDataReceived(byte[] data, String message);
    }
    
    public interface BluetoothConnectionListener {
        public void onDeviceConnected(String name, String address);
        public void onDeviceDisconnected();
        public void onDeviceConnectionFailed();
    }
    
    public interface AutoConnectionListener {
        public void onAutoConnectionStarted();
        public void onNewConnection(String name, String address);
    }
    
    public boolean isBluetoothAvailable() {
        try {
            if (mBluetoothAdapter == null || mBluetoothAdapter.getAddress().equals(null))
                return false;
        } catch (RuntimeException e) {
             // NullPointerException, or SecurityException on Android 12+ when
             // BLUETOOTH_CONNECT is not granted (getAddress is permission-gated).
             return false;
        }
        return true;
    }
    
    public boolean isBluetoothEnabled() {
        try {
            return mBluetoothAdapter != null && mBluetoothAdapter.isEnabled();
        } catch (RuntimeException e) {
            return false;
        }
    }
    
    public boolean isServiceAvailable() {
        return mChatService != null;
    }
    
    public boolean isAutoConnecting() {
        return isAutoConnecting;
    }
    
    public boolean startDiscovery() {
        try {
            return mBluetoothAdapter != null && mBluetoothAdapter.startDiscovery();
        } catch (SecurityException e) {
            return false;
        }
    }

    public boolean isDiscovery() {
        try {
            return mBluetoothAdapter != null && mBluetoothAdapter.isDiscovering();
        } catch (SecurityException e) {
            return false;
        }
    }

    public boolean cancelDiscovery() {
        try {
            return mBluetoothAdapter != null && mBluetoothAdapter.cancelDiscovery();
        } catch (SecurityException e) {
            return false;
        }
    }
    
    public void setupService() {
        mChatService = new BluetoothService(mContext, mHandler);
    }
    
    public BluetoothAdapter getBluetoothAdapter() {
        return mBluetoothAdapter;
    }
    
    public int getServiceState() {
        if(mChatService != null) 
            return mChatService.getState();
        else 
            return -1;
    }
    
    public void startService(boolean isAndroid) {
        if (mChatService != null) {
            if (mChatService.getState() == BluetoothState.STATE_NONE) {
                isServiceRunning = true;
                mChatService.start(isAndroid);
                BluetoothSPP.this.isAndroid = isAndroid;
            }
        }
    }
    
    public void stopService() {
        // Stop once, now. No delayed second stop: setDeviceTarget() starts
        // a new session right after this call, and a timer would kill it.
        if (mChatService != null) {
            isServiceRunning = false;
            mChatService.stop();
        }
    }
    
    public void setDeviceTarget(boolean isAndroid) {
        stopService();
        startService(isAndroid);
        BluetoothSPP.this.isAndroid = isAndroid;
    }
    
    @SuppressLint("HandlerLeak")
    private final Handler mHandler = new Handler(Looper.getMainLooper()) {
        public void handleMessage(Message msg) {
            switch (msg.what) {
            case BluetoothState.MESSAGE_WRITE:
                break;
            case BluetoothState.MESSAGE_READ:
                byte[] readBuf = (byte[]) msg.obj;
                if(readBuf != null && readBuf.length > 0) {
                    if(mDataReceivedListener != null)
                        mDataReceivedListener.onDataReceived(readBuf, new String(readBuf));
                }
                break;
            case BluetoothState.MESSAGE_DEVICE_NAME:
                mDeviceName = msg.getData().getString(BluetoothState.DEVICE_NAME);
                mDeviceAddress = msg.getData().getString(BluetoothState.DEVICE_ADDRESS);
                if(mBluetoothConnectionListener != null)
                    mBluetoothConnectionListener.onDeviceConnected(mDeviceName, mDeviceAddress);
                isConnected = true;
                break;
            case BluetoothState.MESSAGE_TOAST:
                Toast.makeText(mContext, msg.getData().getString(BluetoothState.TOAST)
                        , Toast.LENGTH_SHORT).show();
                break;
            case BluetoothState.MESSAGE_STATE_CHANGE:
                if(mBluetoothStateListener != null)
                    mBluetoothStateListener.onServiceStateChanged(msg.arg1);
                if(isConnected && msg.arg1 != BluetoothState.STATE_CONNECTED) {
                    if(mBluetoothConnectionListener != null)
                        mBluetoothConnectionListener.onDeviceDisconnected();
                    if(isAutoConnectionEnabled) {
                        isAutoConnectionEnabled = false;
                        autoConnect(keyword);
                    }
                    isConnected = false;
                    mDeviceName = null;
                    mDeviceAddress = null;
                }
                
                if(!isConnecting && msg.arg1 == BluetoothState.STATE_CONNECTING) {
                    isConnecting = true;
                } else if(isConnecting) {
                    if(msg.arg1 != BluetoothState.STATE_CONNECTED) {
                        if(mBluetoothConnectionListener != null)
                            mBluetoothConnectionListener.onDeviceConnectionFailed();
                    }
                    isConnecting = false;
                }
                break;
            }
        }
    };
    
    public void stopAutoConnect() {
        if (isAutoConnectionEnabled) {
            isAutoConnectionEnabled = false;
            // Restore the previous callback
            mBluetoothConnectionListener = mBluetoothConnectionListenerSecondary;
        }
    }
    
    public void connect(Intent data) {
        if (data == null || data.getExtras() == null) return;
        connect(data.getExtras().getString(BluetoothState.EXTRA_DEVICE_ADDRESS));
    }

    public void connect(String address) {
        if (mChatService == null || mBluetoothAdapter == null || address == null) return;
        BluetoothDevice device;
        try {
            device = mBluetoothAdapter.getRemoteDevice(address);
        } catch (IllegalArgumentException | SecurityException e) {
            return;
        }
        mChatService.connect(device);
    }
    
    public void disconnect() {
        if(mChatService != null) {
            isServiceRunning = false;
            mChatService.stop();
            if(mChatService.getState() == BluetoothState.STATE_NONE) {
                isServiceRunning = true;
                mChatService.start(BluetoothSPP.this.isAndroid);
            }
        }
    }
    
    public void setBluetoothStateListener (BluetoothStateListener listener) {
        mBluetoothStateListener = listener;
    }
    
    public void setOnDataReceivedListener (OnDataReceivedListener listener) {
        mDataReceivedListener = listener;
    }
    
    public void setBluetoothConnectionListener (BluetoothConnectionListener listener) {
        // We can't replace the primary callback if AutoConnection is enabled
        if (isAutoConnectionEnabled) {
            mBluetoothConnectionListenerSecondary = listener;
        } else {
            mBluetoothConnectionListener = listener;
        }
    }
    
    public void setAutoConnectionListener(AutoConnectionListener listener) {
        mAutoConnectionListener = listener;
    }
    
    public void enable() {
        if (mBluetoothAdapter == null) {
            return;
        }
        try {
            mBluetoothAdapter.enable();
        } catch (RuntimeException e) {
            Log.w("BluetoothSPP", "Bluetooth enable failed", e);
        }
    }
    
    // Returns true only when the bytes were handed to a connected socket;
    // false when there is no service or the link is not STATE_CONNECTED.
    public boolean send(byte[] data, boolean CRLF) {
        if(data == null || mChatService == null || mChatService.getState() != BluetoothState.STATE_CONNECTED) {
            return false;
        }
        if(CRLF) {
            byte[] data2 = new byte[data.length + 2];
            for(int i = 0 ; i < data.length ; i++)
                data2[i] = data[i];
            data2[data2.length - 2] = 0x0A;
            data2[data2.length - 1] = 0x0D;
            return mChatService.write(data2);
        } else {
            return mChatService.write(data);
        }
    }
    
    public boolean send(String data, boolean CRLF) {
        if(data == null || mChatService == null || mChatService.getState() != BluetoothState.STATE_CONNECTED) {
            return false;
        }
        if(CRLF)
            data += "\r\n";
        return mChatService.write(data.getBytes());
    }
    
    public String getConnectedDeviceName() {
        return mDeviceName;
    }
    
    public String getConnectedDeviceAddress() {
        return mDeviceAddress;
    }
    
    public String[] getPairedDeviceName() {
        Set<BluetoothDevice> devices = pairedDevices();
        String[] name_list = new String[devices.size()];
        int c = 0;
        for (BluetoothDevice device : devices) {
            try {
                name_list[c] = device.getName();
            } catch (RuntimeException e) {
                name_list[c] = null;
            }
            c++;
        }
        return name_list;
    }

    private Set<BluetoothDevice> pairedDevices() {
        if (mBluetoothAdapter == null) {
            return java.util.Collections.emptySet();
        }
        try {
            Set<BluetoothDevice> devices = mBluetoothAdapter.getBondedDevices();
            return devices == null ? java.util.Collections.emptySet() : devices;
        } catch (RuntimeException e) {
            return java.util.Collections.emptySet();
        }
    }
    
    public String[] getPairedDeviceAddress() {
        Set<BluetoothDevice> devices = pairedDevices();
        String[] address_list = new String[devices.size()];
        int c = 0;
        for (BluetoothDevice device : devices) {
            try {
                address_list[c] = device.getAddress();
            } catch (RuntimeException e) {
                address_list[c] = null;
            }
            c++;
        }
        return address_list;
    }
    
    
    public void autoConnect(String keywordName) {
        if(!isAutoConnectionEnabled) {
            keyword = keywordName;
            isAutoConnectionEnabled = true;
            if(mAutoConnectionListener != null)
                mAutoConnectionListener.onAutoConnectionStarted();
            final ArrayList<String> arr_filter_address = new ArrayList<String>();
            final ArrayList<String> arr_filter_name = new ArrayList<String>();
            String[] arr_name = getPairedDeviceName();
            String[] arr_address = getPairedDeviceAddress();
            for(int i = 0 ; i < arr_name.length && i < arr_address.length ; i++) {
                if(arr_name[i] != null && arr_address[i] != null
                        && keywordName != null && arr_name[i].contains(keywordName)) {
                    arr_filter_address.add(arr_address[i]);
                    arr_filter_name.add(arr_name[i]);
                }
            }

            // Save the previously existing callback
            mBluetoothConnectionListenerSecondary = mBluetoothConnectionListener;

            mBluetoothConnectionListener = new BluetoothConnectionListener() {
                public void onDeviceConnected(String name, String address) {
                    isAutoConnecting = false;
                    // Run the secondary callback
                    if(mBluetoothConnectionListenerSecondary != null) {
                        mBluetoothConnectionListenerSecondary.onDeviceConnected(name,address);
                    }
                }
    
                public void onDeviceDisconnected() {
                    // Run the secondary callback
                    if(mBluetoothConnectionListenerSecondary != null) {
                        mBluetoothConnectionListenerSecondary.onDeviceDisconnected();
                    }

                }
                public void onDeviceConnectionFailed() {
                	Log.e("CHeck", "Failed");
                    if(isServiceRunning) {
                        if(isAutoConnectionEnabled) {
                            c++;
                            if(c >= arr_filter_address.size())
                                c = 0;
                            isAutoConnecting = true;
                            connect(arr_filter_address.get(c));
                            Log.e("CHeck", "Connect");
                            if(mAutoConnectionListener != null)
                                mAutoConnectionListener.onNewConnection(arr_filter_name.get(c)
                                    , arr_filter_address.get(c));
                        } else {
                            isAutoConnecting = false;
                        }

                        // Run the secondary callback (can't fail is AutoConnection is disabled)
                        if(mBluetoothConnectionListenerSecondary != null) {
                            mBluetoothConnectionListenerSecondary.onDeviceConnectionFailed();
                        }

                    }
                }
            };

            c = 0;
            if (arr_filter_address.size() > 0) {
                if (!isConnected) {
                    // Connect() breaks when it's already connected
                    if(mAutoConnectionListener != null)
                        mAutoConnectionListener.onNewConnection(arr_name[c], arr_address[c]);
                    isAutoConnecting = true;
                    connect(arr_filter_address.get(c));
                }
            } else { 
                Toast.makeText(mContext, 
                        mContext.getResources().getString(R.string.message_device_name_mismatch)
                        , Toast.LENGTH_SHORT).show();
            }
        }
    }
}
