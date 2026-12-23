package com.example.monitor;

import android.Manifest;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.monitor.comm.BluetoothService;
import com.example.monitor.comm.DeviceData;
import com.example.monitor.core.MeasurementService;
import com.example.monitor.data.MonitorRepository;
import com.example.monitor.model.AlertRecord;
import com.example.monitor.model.Bed;
import com.example.monitor.ui.BedAdapter;
import com.example.monitor.ui.RealtimeActivity;
import com.example.monitor.ui.SettingsActivity;
import com.example.monitor.util.Fmt;

import java.util.ArrayList;
import java.util.List;

/**
 * 多床总览（应用入口）。
 *
 * <p>职责：集中展示全部床位与核心数值、异常置顶、未处理报警汇总、快速跳转单床。
 */
public class MainActivity extends AppCompatActivity implements BluetoothService.Listener {

    private MonitorRepository repo;
    private BedAdapter adapter;
    private TextView tvSummary;
    private TextView tvEmpty;
    private ListView lvBeds;

    private BluetoothService bluetooth;
    /** 当前「模拟测量」的目标床位 */
    private Bed simTarget;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        repo = MonitorRepository.get(this);
        repo.seedDemoDataIfEmpty();

        tvSummary = findViewById(R.id.tvSummary);
        tvEmpty = findViewById(R.id.tvEmpty);
        lvBeds = findViewById(R.id.lvBeds);

        adapter = new BedAdapter(this);
        lvBeds.setAdapter(adapter);
        lvBeds.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openBed(adapter.getItem(position));
            }
        });

        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        findViewById(R.id.btnAlerts).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAlerts();
            }
        });
        findViewById(R.id.btnSimulate).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                simulateMeasure();
            }
        });

        bluetooth = new BluetoothService();
        bluetooth.setListener(this);

        requestRuntimePermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bluetooth != null) {
            bluetooth.disconnect();
        }
    }

    // ==================== 数据刷新 ====================

    private void refresh() {
        List<Bed> beds = repo.listBeds();
        adapter.setBeds(beds);
        int unhandled = repo.countUnhandledAlerts();
        tvSummary.setText("未处理报警 " + unhandled + " 条 · 在监 " + occupiedCount(beds) + " 床");
        tvSummary.setTextColor(unhandled > 0 ? 0xFFE53935 : 0xFF424242);
        tvEmpty.setVisibility(beds.isEmpty() ? View.VISIBLE : View.GONE);
        lvBeds.setVisibility(beds.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private int occupiedCount(List<Bed> beds) {
        int n = 0;
        for (Bed b : beds) {
            if (b.occupied()) {
                n++;
            }
        }
        return n;
    }

    private void openBed(Bed bed) {
        if (bed == null) {
            return;
        }
        if (!bed.occupied()) {
            Toast.makeText(this, bed.bedNo + " 床为空床", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(this, RealtimeActivity.class);
        intent.putExtra(RealtimeActivity.EXTRA_PATIENT_ID, bed.patientId);
        intent.putExtra(RealtimeActivity.EXTRA_BED_NO, bed.bedNo);
        startActivity(intent);
    }

    // ==================== 模拟测量 ====================

    private void simulateMeasure() {
        List<Bed> beds = new ArrayList<>();
        for (Bed b : repo.listBeds()) {
            if (b.occupied()) {
                beds.add(b);
            }
        }
        if (beds.isEmpty()) {
            Toast.makeText(this, "没有已入住的床位", Toast.LENGTH_SHORT).show();
            return;
        }
        simTarget = beds.get((int) (System.currentTimeMillis() % beds.size()));
        Toast.makeText(this, "模拟 " + simTarget.bedNo + " 床测量", Toast.LENGTH_SHORT).show();
        bluetooth.simulateMeasure();
    }

    @Override
    public void onData(DeviceData data) {
        if (simTarget == null) {
            return;
        }
        MeasurementService.record(this, simTarget.patientId, simTarget.bedNo, data, "");
        refresh();
    }

    @Override
    public void onLive(double temperature, int sbp, int dbp, int pulse) {
        // 多床页不展示实时过程值，单床页负责刷新
    }

    @Override
    public void onCuff(int cuffPres) {
        // 多床页不展示袖带压
    }

    @Override
    public void onStateChange(int state, String message) {
        // 多床页只需要在异常时提示
        if (state == BluetoothService.STATE_ERROR) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    // ==================== 报警汇总 ====================

    private void showAlerts() {
        final List<AlertRecord> alerts = repo.listAlerts(true, 30);
        if (alerts.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("未处理报警")
                    .setMessage("当前没有未处理的报警")
                    .setPositiveButton("好", null)
                    .show();
            return;
        }
        final String[] items = new String[alerts.size()];
        for (int i = 0; i < alerts.size(); i++) {
            AlertRecord a = alerts.get(i);
            items[i] = a.bedNo + "床  " + a.type + "  " + Fmt.dateTime(a.ts) + "\n" + a.reason;
        }
        new AlertDialog.Builder(this)
                .setTitle("未处理报警（点击可标记已处理）")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        repo.markAlertHandled(alerts.get(which).id, "已在报警列表确认");
                        refresh();
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    // ==================== 权限 ====================

    private void requestRuntimePermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                need.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (!need.isEmpty()) {
            ActivityCompat.requestPermissions(this, need.toArray(new String[0]), 1001);
        }
    }
}
