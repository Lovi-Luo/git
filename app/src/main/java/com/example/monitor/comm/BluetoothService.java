package com.example.monitor.comm;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.util.Random;
import java.util.UUID;

/**
 * 蓝牙通信服务：连接实验箱、接收数据、向上层回调标准数据。
 *
 * <p>连接状态：{@link #STATE_DISCONNECTED} → {@link #STATE_CONNECTING} →
 * {@link #STATE_CONNECTED}，异常时为 {@link #STATE_ERROR}。
 * 回调统一切回主线程，UI 可直接刷新。
 */
public class BluetoothService {

    private static final String TAG = "BluetoothService";
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public static final int STATE_DISCONNECTED = 0;
    public static final int STATE_CONNECTING = 1;
    public static final int STATE_CONNECTED = 2;
    public static final int STATE_ERROR = 3;
    public static final int STATE_DEMO = 4;

    public interface Listener {
        void onData(DeviceData data);

        void onStateChange(int state, String message);
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final FrameParser parser = new GenericFrameParser();
    private final Random random = new Random();

    private Listener listener;
    private BluetoothSocket socket;
    private Thread readThread;
    private volatile boolean running;
    private int state = STATE_DISCONNECTED;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public int getState() {
        return state;
    }

    public boolean isConnected() {
        return state == STATE_CONNECTED || state == STATE_DEMO;
    }

    /** 连接指定 MAC 地址的设备。需已获得 BLUETOOTH_CONNECT 权限。 */
    @SuppressLint("MissingPermission")
    public void connect(String address) {
        disconnect();
        changeState(STATE_CONNECTING, "正在连接 " + address);
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                changeState(STATE_ERROR, "本机不支持蓝牙");
                return;
            }
            BluetoothDevice device = adapter.getRemoteDevice(address);
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
            adapter.cancelDiscovery();
            socket.connect();
            running = true;
            changeState(STATE_CONNECTED, "已连接");
            startReadLoop();
        } catch (SecurityException e) {
            changeState(STATE_ERROR, "缺少蓝牙权限");
        } catch (IOException e) {
            Log.w(TAG, "connect failed", e);
            changeState(STATE_ERROR, "连接失败：" + e.getMessage());
            closeQuietly();
        }
    }

    private void startReadLoop() {
        readThread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] buffer = new byte[256];
                try {
                    InputStream in = socket.getInputStream();
                    while (running) {
                        int n = in.read(buffer);
                        if (n <= 0) {
                            continue;
                        }
                        DeviceData data = parser.parse(buffer, n);
                        if (data != null) {
                            deliver(data);
                        }
                    }
                } catch (IOException e) {
                    if (running) {
                        changeState(STATE_ERROR, "连接中断");
                    }
                }
            }
        }, "bt-read");
        readThread.start();
    }

    /** 下发控制指令（启动测量 / 停止 / 参数设置），按真实协议补充指令字节。 */
    public void sendCommand(byte[] command) {
        if (socket == null || !socket.isConnected()) {
            return;
        }
        try {
            socket.getOutputStream().write(command);
            socket.getOutputStream().flush();
        } catch (IOException e) {
            Log.w(TAG, "send failed", e);
        }
    }

    /**
     * 演示模式：没有实验箱时生成一条随机测量数据，用于调通 UI 与报警链路。
     */
    public void simulateMeasure() {
        DeviceData d = new DeviceData();
        d.temperature = 36.2 + random.nextInt(30) / 10.0;      // 36.2 ~ 39.1
        d.sbp = 105 + random.nextInt(70);                       // 105 ~ 174
        d.dbp = 65 + random.nextInt(40);                        // 65 ~ 104
        d.pulse = 58 + random.nextInt(45);                      // 58 ~ 102
        d.ts = System.currentTimeMillis();
        if (state == STATE_DISCONNECTED) {
            changeState(STATE_DEMO, "演示数据模式");
        }
        deliver(d);
    }

    public void disconnect() {
        running = false;
        closeQuietly();
        if (state != STATE_DISCONNECTED) {
            changeState(STATE_DISCONNECTED, "已断开");
        }
    }

    private void closeQuietly() {
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
        socket = null;
    }

    private void deliver(final DeviceData data) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) {
                    listener.onData(data);
                }
            }
        });
    }

    private void changeState(final int newState, final String message) {
        state = newState;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (listener != null) {
                    listener.onStateChange(newState, message);
                }
            }
        });
    }
}
