package com.example.monitor.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.monitor.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 蓝牙设备选择页：列出已配对设备 + 扫描附近设备，点击后把 MAC 回传给上一页。
 *
 * <p>对应原厂 BluetoothListActivity，权限换成 Android 12+ 的
 * BLUETOOTH_SCAN / BLUETOOTH_CONNECT（本项目 minSdk 33，无需定位权限）。
 */
public class BluetoothDeviceActivity extends AppCompatActivity {

    /** 回传 MAC 的 key，与原厂 DEVICE_ADDRESS 一致。 */
    public static final String EXTRA_DEVICE_ADDRESS = "device_address";

    private static final String TAG = "BtDeviceActivity";
    private static final int REQ_PERMISSION = 21;

    /** 本轮扫描到的新设备数量（不含已配对） */
    private int foundCount;

    private final List<DeviceItem> items = new ArrayList<>();
    private DeviceAdapter adapter;

    private BluetoothAdapter bluetoothAdapter;
    private TextView tvStatus;
    private Button btnScan;

    /** 等待配对成功的设备地址，配对完成后直接回传 */
    private String pendingBondAddress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bt_device);
        setTitle("选择蓝牙设备");

        tvStatus = findViewById(R.id.tvBtStatus);
        btnScan = findViewById(R.id.btnScan);
        ListView lv = findViewById(R.id.lvDevices);

        adapter = new DeviceAdapter(this, items);
        lv.setAdapter(adapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                onDeviceClicked(items.get(position));
            }
        });

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        if (bluetoothAdapter == null) {
            tvStatus.setText("本机不支持蓝牙");
            btnScan.setEnabled(false);
            return;
        }

        btnScan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startScan();
            }
        });

        // 先注册广播，再开始扫描：ACTION_FOUND 是系统蓝牙进程发出的，
        // 必须用 RECEIVER_EXPORTED，否则 Android 13+ 收不到。
        registerReceiverCompat();

        if (!hasPermissions()) {
            requestPermissions(new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT}, REQ_PERMISSION);
        } else {
            loadBonded();
            startScan();
        }
    }

    private boolean hasPermissions() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMISSION) {
            return;
        }
        if (hasPermissions()) {
            loadBonded();
            startScan();
        } else {
            tvStatus.setText("未授予蓝牙权限，无法搜索设备");
            Toast.makeText(this, "未授予蓝牙权限，无法搜索设备", Toast.LENGTH_SHORT).show();
        }
    }

    // ==================== 列表 ====================

    /** 已配对设备：直接列出来，方便现场快速连上实验箱。 */
    @SuppressLint("MissingPermission")
    private void loadBonded() {
        items.clear();
        try {
            Set<BluetoothDevice> bonded = bluetoothAdapter.getBondedDevices();
            for (BluetoothDevice d : bonded) {
                items.add(new DeviceItem(safeName(d), d.getAddress(), true));
            }
        } catch (SecurityException ignored) {
        }
        adapter.notifyDataSetChanged();
    }

    @SuppressLint("MissingPermission")
    private void startScan() {
        if (!hasPermissions()) {
            return;
        }
        try {
            if (!bluetoothAdapter.isEnabled()) {
                tvStatus.setText("蓝牙未开启，请先在系统设置里打开蓝牙");
                return;
            }
            if (bluetoothAdapter.isDiscovering()) {
                bluetoothAdapter.cancelDiscovery();
            }
            // 保留已配对项，只清空扫描结果
            for (int i = items.size() - 1; i >= 0; i--) {
                if (!items.get(i).bonded) {
                    items.remove(i);
                }
            }
            adapter.notifyDataSetChanged();
            foundCount = 0;
            boolean started = bluetoothAdapter.startDiscovery();
            Log.d(TAG, "startDiscovery -> " + started);
            if (!started) {
                tvStatus.setText("启动扫描失败：可能其他应用正在扫描蓝牙，稍后再试");
                return;
            }
            tvStatus.setText("正在扫描附近设备…");
        } catch (SecurityException e) {
            tvStatus.setText("缺少蓝牙权限");
        }
    }

    private void onDeviceClicked(DeviceItem item) {
        if (!hasPermissions()) {
            return;
        }
        try {
            if (bluetoothAdapter.isDiscovering()) {
                bluetoothAdapter.cancelDiscovery();
            }
            BluetoothDevice device = bluetoothAdapter.getRemoteDevice(item.address);
            if (device.getBondState() == BluetoothDevice.BOND_BONDED) {
                returnResult(item.address);
            } else {
                // 未配对：先配对，配对成功后自动回传
                pendingBondAddress = item.address;
                tvStatus.setText("正在配对 " + item.name + " …");
                device.createBond();
                Toast.makeText(this, "正在配对，请稍候", Toast.LENGTH_SHORT).show();
            }
        } catch (SecurityException e) {
            tvStatus.setText("缺少蓝牙权限");
        }
    }

    private void returnResult(String address) {
        Intent data = new Intent();
        data.putExtra(EXTRA_DEVICE_ADDRESS, address);
        setResult(Activity.RESULT_OK, data);
        finish();
    }

    // ==================== 广播 ====================

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (action == null) {
                return;
            }
            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                BluetoothDevice device = getDevice(intent);
                if (device == null) {
                    return;
                }
                addFound(device);
            } else if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(action)) {
                tvStatus.setText("正在扫描附近设备…（已发现 0 台）");
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                if (foundCount == 0) {
                    tvStatus.setText("没扫到新设备：确认实验箱已开机并在“可被发现”状态，"
                            + "或直接在已配对列表里点它");
                } else {
                    tvStatus.setText("扫描结束，共发现 " + foundCount + " 台（点击设备连接）");
                }
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                BluetoothDevice device = getDevice(intent);
                if (device == null) {
                    return;
                }
                int bondState = device.getBondState();
                if (bondState == BluetoothDevice.BOND_BONDED) {
                    loadBonded();
                    if (device.getAddress().equals(pendingBondAddress)) {
                        pendingBondAddress = null;
                        returnResult(device.getAddress());
                    }
                } else if (bondState == BluetoothDevice.BOND_NONE) {
                    tvStatus.setText("配对失败或已取消，请重试");
                    pendingBondAddress = null;
                }
            }
        }
    };

    @SuppressLint("MissingPermission")
    private BluetoothDevice getDevice(Intent intent) {
        return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }

    @SuppressLint("MissingPermission")
    private void addFound(BluetoothDevice device) {
        String address;
        try {
            address = device.getAddress();
        } catch (SecurityException e) {
            return;
        }
        for (DeviceItem it : items) {
            if (it.address.equalsIgnoreCase(address)) {
                return;
            }
        }
        String name = safeName(device);
        Log.d(TAG, "found: " + name + " " + address);
        items.add(new DeviceItem(name, address, false));
        foundCount++;
        adapter.notifyDataSetChanged();
        tvStatus.setText("正在扫描附近设备…（已发现 " + foundCount + " 台）");
    }

    @SuppressLint("MissingPermission")
    private String safeName(BluetoothDevice device) {
        try {
            String name = device.getName();
            if (name != null && !name.isEmpty()) {
                return name;
            }
        } catch (SecurityException ignored) {
        }
        return "未知设备";
    }

    private void registerReceiverCompat() {
        if (receiverRegistered || bluetoothAdapter == null) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        // 蓝牙广播来自系统蓝牙进程，必须 EXPORTED，NOT_EXPORTED 在 Android 13+ 会收不到
        ContextCompat.registerReceiver(this, receiver, filter,
                ContextCompat.RECEIVER_EXPORTED);
        receiverRegistered = true;
    }

    private boolean receiverRegistered;

    @Override
    protected void onStart() {
        super.onStart();
        if (bluetoothAdapter != null && !receiverRegistered) {
            registerReceiverCompat();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (receiverRegistered) {
            unregisterReceiver(receiver);
            receiverRegistered = false;
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bluetoothAdapter != null) {
            try {
                if (bluetoothAdapter.isDiscovering()) {
                    bluetoothAdapter.cancelDiscovery();
                }
            } catch (SecurityException ignored) {
            }
        }
    }

    // ==================== 列表项 ====================

    private static class DeviceItem {
        final String name;
        final String address;
        final boolean bonded;

        DeviceItem(String name, String address, boolean bonded) {
            this.name = name;
            this.address = address;
            this.bonded = bonded;
        }
    }

    private static class DeviceAdapter extends ArrayAdapter<DeviceItem> {

        DeviceAdapter(Context context, List<DeviceItem> data) {
            super(context, 0, data);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(getContext())
                        .inflate(R.layout.item_bt_device, parent, false);
            }
            DeviceItem item = getItem(position);
            TextView tvName = view.findViewById(R.id.tvName);
            TextView tvMac = view.findViewById(R.id.tvMac);
            if (item != null) {
                tvName.setText(item.bonded ? item.name + "（已配对）" : item.name);
                tvMac.setText(item.address);
            }
            return view;
        }
    }
}
