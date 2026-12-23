package com.example.monitor.comm;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.monitor.comm.proto.PackUnpack;
import com.example.monitor.comm.proto.ProParaBoardData;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Random;
import java.util.UUID;

/**
 * 蓝牙通信服务：按实验箱原厂协议（10 字节定长帧）接收体温与无创血压。
 *
 * <p>数据链路：SPP 字节流 → {@link PackUnpack#unpackData(int)} 逐字节解帧 →
 * {@link ProParaBoardData#proAllPara(int[])} 拆字段 → 回调上层。
 *
 * <p>两种回调：
 * <ul>
 *   <li>{@link Listener#onLive} 实时过程值（体温帧、血压结果 1 帧），只刷新界面、不落库；</li>
 *   <li>{@link Listener#onData} 一次完整测量（收到血压结果 2 帧），由上层落库 + 报警。</li>
 * </ul>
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
        /** 一次完整测量（血压结果 2 帧到达时触发）。 */
        void onData(DeviceData data);

        /** 连接状态变化。 */
        void onStateChange(int state, String message);

        /**
         * 实时过程值，只用于界面刷新。未更新的字段传 0。
         */
        void onLive(double temperature, int sbp, int dbp, int pulse);

        /** 测量过程中的袖带压实测值（mmHg），用于"正在充气/放气"的实时反馈。 */
        void onCuff(int cuffPres);
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final PackUnpack unpacker = new PackUnpack();
    private final PackUnpack commandPacker = new PackUnpack();
    private final ProParaBoardData boardData = new ProParaBoardData();
    private final Random random = new Random();

    private byte[] nibpStartCmd;
    private byte[] nibpStopCmd;
    private volatile boolean nibpMeasuring;

    public BluetoothService() {
        initNibpCmd();
    }

    /**
     * 生成血压启动 / 停止指令帧（原厂 MainActivity.initNIBPCmd 的打包方式）。
     * 启动：模块 0x14、二级 0x00；停止：模块 0x14、二级 0x01，其余位由 packData 补数据头与校验和。
     */
    private void initNibpCmd() {
        int[] buf = new int[10];
        buf[0] = PackUnpack.MODULE_NIBP;
        buf[1] = 0x80;
        commandPacker.packData(buf);
        nibpStartCmd = toBytes(buf);

        buf = new int[10];
        buf[0] = PackUnpack.MODULE_NIBP;
        buf[1] = 0x81;
        commandPacker.packData(buf);
        nibpStopCmd = toBytes(buf);
    }

    private static byte[] toBytes(int[] src) {
        byte[] out = new byte[src.length];
        for (int i = 0; i < src.length; i++) {
            out[i] = (byte) src[i];
        }
        return out;
    }

    /** 正在测量血压中。 */
    public boolean isMeasuring() {
        return nibpMeasuring;
    }

    /** 下发启动测量指令，未连接时返回 false。 */
    public boolean startNibpMeasurement() {
        if (!isConnected()) {
            return false;
        }
        sendCommand(nibpStartCmd);
        nibpMeasuring = true;
        return true;
    }

    /** 下发停止测量指令（中途放弃）。 */
    public void stopNibpMeasurement() {
        sendCommand(nibpStopCmd);
        nibpMeasuring = false;
    }

    private volatile Listener listener;
    private volatile BluetoothSocket socket;
    private Thread connectThread;
    private Thread readThread;
    private volatile boolean running;
    private volatile int state = STATE_DISCONNECTED;
    private String deviceName = "";

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public int getState() {
        return state;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public boolean isConnected() {
        return state == STATE_CONNECTED;
    }

    /** 连接指定 MAC 地址的设备。需已获得 BLUETOOTH_CONNECT 权限。 */
    public void connect(final String address) {
        disconnect();
        changeState(STATE_CONNECTING, "正在连接 " + address);

        connectThread = new Thread(new Runnable() {
            @Override
            public void run() {
                doConnect(address);
            }
        }, "bt-connect");
        connectThread.start();
    }

    @SuppressLint("MissingPermission")
    private void doConnect(String address) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            changeState(STATE_ERROR, "本机不支持蓝牙");
            return;
        }

        BluetoothDevice device;
        String name = address;
        try {
            adapter.cancelDiscovery();
            device = adapter.getRemoteDevice(address);
            String n = device.getName();
            if (n != null && !n.isEmpty()) {
                name = n;
            }
        } catch (IllegalArgumentException e) {
            changeState(STATE_ERROR, "MAC 地址无效：" + address);
            return;
        } catch (SecurityException e) {
            changeState(STATE_ERROR, "缺少蓝牙权限");
            return;
        }

        // 第一条通道：标准 SPP UUID
        try {
            BluetoothSocket s = device.createRfcommSocketToServiceRecord(SPP_UUID);
            s.connect();
            socket = s;
        } catch (IOException e) {
            Log.w(TAG, "SPP connect failed, retry channel 1", e);
            closeQuietly();
            // 回退：部分模块只监听 channel 1
            try {
                Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                BluetoothSocket s = (BluetoothSocket) m.invoke(device, 1);
                s.connect();
                socket = s;
            } catch (Exception e2) {
                Log.w(TAG, "fallback connect failed", e2);
                closeQuietly();
                changeState(STATE_ERROR, "连接失败，请确认设备已上电并在配对列表里");
                return;
            }
        } catch (SecurityException e) {
            changeState(STATE_ERROR, "缺少蓝牙权限");
            return;
        }

        deviceName = name;
        running = true;
        changeState(STATE_CONNECTED, "已连接 " + name);
        startReadLoop();
    }

    private void startReadLoop() {
        readThread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] buffer = new byte[512];
                try {
                    InputStream in = socket.getInputStream();
                    while (running) {
                        int n = in.read(buffer);
                        if (n <= 0) {
                            continue;
                        }
                        for (int i = 0; i < n; i++) {
                            int b = buffer[i] & 0xFF;
                            if (unpacker.unpackData(b)) {
                                int[] frame = unpacker.getUnpackResult();
                                boardData.proAllPara(frame);
                                handleFrame(frame);
                            }
                        }
                    }
                } catch (IOException e) {
                    if (running) {
                        closeQuietly();
                        changeState(STATE_ERROR, "连接中断");
                    }
                }
            }
        }, "bt-read");
        readThread.start();
    }

    /** 按模块 ID + 二级 ID 决定这次回调是过程值还是完整测量。 */
    private void handleFrame(int[] frame) {
        switch (frame[0]) {
            case PackUnpack.MODULE_TEMP:
                if (frame[1] == PackUnpack.DAT_TEMP_DATA) {
                    postLive(boardData.getTemp1(), 0, 0, 0);
                }
                break;
            case PackUnpack.MODULE_NIBP:
                if (frame[1] == PackUnpack.DAT_NIBP_CUFPRE) {
                    // 充气/放气过程中的袖带压实测值，给界面做实时反馈
                    postCuff(boardData.getNIBPCuffPres());
                } else if (frame[1] == PackUnpack.DAT_NIBP_RSLT1) {
                    // 收缩压 / 舒张压 / 平均压出来了，先刷界面
                    postLive(0, boardData.getNIBPSysPres(), boardData.getNIBPDiaPres(), 0);
                } else if (frame[1] == PackUnpack.DAT_NIBP_RSLT2) {
                    // 脉率 + 测量结束，凑成一次完整测量
                    nibpMeasuring = false;
                    int sys = boardData.getNIBPSysPres();
                    int dia = boardData.getNIBPDiaPres();
                    if (sys > 0 && dia > 0) {
                        double temp = boardData.getTemp1();
                        if (temp < 30 || temp > 45) {
                            temp = 0;          // 体温未接或未测，不写脏数据
                        }
                        DeviceData d = new DeviceData(temp, sys, dia,
                                boardData.getNIBPPulseRate());
                        d.ts = System.currentTimeMillis();
                        deliver(d);
                    }
                }
                break;
            default:
                break;
        }
    }

    /** 下发控制指令（启动测量 / 停止 / 参数设置），指令字节按实验箱协议补充。 */
    public void sendCommand(byte[] command) {
        BluetoothSocket s = socket;
        if (s == null || !s.isConnected()) {
            return;
        }
        try {
            s.getOutputStream().write(command);
            s.getOutputStream().flush();
        } catch (IOException e) {
            Log.w(TAG, "send failed", e);
        }
    }

    /** 演示模式：没有实验箱时生成一条随机测量，用于调通 UI 与报警链路。 */
    public void simulateMeasure() {
        DeviceData d = new DeviceData();
        d.temperature = 36.2 + random.nextInt(30) / 10.0;      // 36.2 ~ 39.1
        d.sbp = 105 + random.nextInt(70);                      // 105 ~ 174
        d.dbp = 65 + random.nextInt(40);                       // 65 ~ 104
        d.pulse = 58 + random.nextInt(45);                     // 58 ~ 102
        d.ts = System.currentTimeMillis();
        if (state == STATE_DISCONNECTED) {
            changeState(STATE_DEMO, "演示数据模式");
        }
        deliver(d);
    }

    public void disconnect() {
        running = false;
        nibpMeasuring = false;
        closeQuietly();
        if (state != STATE_DISCONNECTED) {
            changeState(STATE_DISCONNECTED, "已断开");
        }
    }

    private void closeQuietly() {
        BluetoothSocket s = socket;
        socket = null;
        try {
            if (s != null) {
                s.close();
            }
        } catch (IOException ignored) {
        }
    }

    private void deliver(final DeviceData data) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                Listener l = listener;
                if (l != null) {
                    l.onData(data);
                }
            }
        });
    }

    private void postLive(final double temp, final int sbp, final int dbp, final int pulse) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                Listener l = listener;
                if (l != null) {
                    l.onLive(temp, sbp, dbp, pulse);
                }
            }
        });
    }

    private void postCuff(final int cuff) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                Listener l = listener;
                if (l != null) {
                    l.onCuff(cuff);
                }
            }
        });
    }

    private void changeState(final int newState, final String message) {
        state = newState;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                Listener l = listener;
                if (l != null) {
                    l.onStateChange(newState, message);
                }
            }
        });
    }
}
