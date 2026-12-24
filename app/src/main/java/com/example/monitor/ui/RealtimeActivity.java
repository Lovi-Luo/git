package com.example.monitor.ui;

import android.Manifest;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.monitor.R;
import com.example.monitor.comm.BluetoothService;
import com.example.monitor.comm.DeviceData;
import com.example.monitor.core.ConfigManager;
import com.example.monitor.core.JudgmentEngine;
import com.example.monitor.core.MeasurementService;
import com.example.monitor.core.VitalCalculator;
import com.example.monitor.data.MonitorRepository;
import com.example.monitor.model.Measurement;
import com.example.monitor.model.Patient;
import com.example.monitor.util.Fmt;

import java.util.List;

/**
 * 单床实时观察：大字数值 + 分级标识 + 趋势曲线 + 复测/备注/历史入口。
 */
public class RealtimeActivity extends AppCompatActivity implements BluetoothService.Listener {

    public static final String EXTRA_PATIENT_ID = "patient_id";
    public static final String EXTRA_BED_NO = "bed_no";

    private static final int REQ_BT_PERMISSION = 31;
    private static final int REQ_PICK_DEVICE = 32;

    private long patientId;
    private String bedNo = "";

    private MonitorRepository repo;
    private ConfigManager cfg;
    private BluetoothService bluetooth;

    private TextView tvTitle;
    private TextView tvTime;
    private TextView tvTemp;
    private TextView tvBp;
    private TextView tvPulse;
    private TextView tvTempLevel;
    private TextView tvBpLevel;
    private TextView tvPp;
    private TextView tvDevice;
    private TextView tvNote;
    private TextView tvCuff;
    private TempWaveView tempWave;
    private CuffWaveView cuffWave;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_realtime);

        repo = MonitorRepository.get(this);
        cfg = ConfigManager.get(this);

        // 单机模式：一台设备只监护一个人，启动时自己拿到（或创建）唯一档案
        patientId = getIntent().getLongExtra(EXTRA_PATIENT_ID, 0);
        Patient current = patientId > 0 ? repo.findPatient(patientId) : null;
        if (current == null) {
            current = ensureSinglePatient();
        }
        patientId = current.id;
        bedNo = current.bedNo == null ? "" : current.bedNo;

        tvTitle = findViewById(R.id.tvTitle);
        tvTime = findViewById(R.id.tvTime);
        tvTemp = findViewById(R.id.tvTemp);
        tvBp = findViewById(R.id.tvBp);
        tvPulse = findViewById(R.id.tvPulse);
        tvTempLevel = findViewById(R.id.tvTempLevel);
        tvBpLevel = findViewById(R.id.tvBpLevel);
        tvPp = findViewById(R.id.tvPp);
        tvDevice = findViewById(R.id.tvDevice);
        tvNote = findViewById(R.id.tvNote);
        tvCuff = findViewById(R.id.tvCuff);
        tempWave = findViewById(R.id.tempWave);
        cuffWave = findViewById(R.id.cuffWave);
        tempWave.setThresholds((float) cfg.getTempLow(), (float) cfg.getTempHigh(),
                (float) cfg.getTempCritical());
        seedTempWave();

        Patient p = repo.findPatient(patientId);
        String name = p == null ? "" : p.name;
        String title = bedNo.isEmpty() ? name : bedNo + " 床 · " + name;
        if (p != null && p.age > 0) {
            title += "（" + p.gender + " " + p.age + " 岁）";
        }
        tvTitle.setText(title);
        setTitle("单床监护");
        tvTitle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editProfile();
            }
        });

        Button btnRetest = findViewById(R.id.btnRetest);
        btnRetest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onMeasureClicked();
            }
        });
        findViewById(R.id.btnBluetooth).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDevicePicker();
            }
        });
        findViewById(R.id.btnNote).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addNote();
            }
        });
        findViewById(R.id.btnHistory).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(RealtimeActivity.this, HistoryActivity.class);
                intent.putExtra(HistoryActivity.EXTRA_PATIENT_ID, patientId);
                intent.putExtra(HistoryActivity.EXTRA_BED_NO, bedNo);
                startActivity(intent);
            }
        });
        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(RealtimeActivity.this, SettingsActivity.class));
            }
        });

        bluetooth = new BluetoothService();
        bluetooth.setListener(this);
        tvDevice.setText("设备：未连接（点上面按钮连接实验箱）");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bluetooth.disconnect();
    }

    // ==================== 刷新 ====================

    private void refresh() {
        Measurement latest = repo.latestMeasurement(patientId);
        if (latest == null) {
            tvTime.setText("最近测量：暂无数据");
            return;
        }
        tvTime.setText("最近测量：" + Fmt.full(latest.ts));
        tvTemp.setText(latest.hasTemperature() ? String.format("%.1f", latest.temperature) : "--");
        tvBp.setText(latest.hasBloodPressure() ? latest.sbp + "/" + latest.dbp : "--/--");
        tvPulse.setText(latest.pulse > 0 ? String.valueOf(latest.pulse) : "--");
        tvPp.setText("脉压 " + latest.pulsePressure + " · MAP " + String.format("%.0f", latest.map));

        tvTempLevel.setText(latest.tempLevel.isEmpty() ? "--" : latest.tempLevel);
        tvTempLevel.setTextColor(severityColor(JudgmentEngine.severityOfTemperature(latest.tempLevel)));
        tvTemp.setTextColor(severityColor(JudgmentEngine.severityOfTemperature(latest.tempLevel)));

        tvBpLevel.setText(latest.bpLevel.isEmpty() ? "--" : latest.bpLevel);
        tvBpLevel.setTextColor(severityColor(JudgmentEngine.severityOfBloodPressure(latest.bpLevel)));
        tvBp.setTextColor(severityColor(JudgmentEngine.severityOfBloodPressure(latest.bpLevel)));

        if (latest.note != null && !latest.note.isEmpty()) {
            tvNote.setVisibility(View.VISIBLE);
            tvNote.setText("备注：" + latest.note);
        } else {
            tvNote.setVisibility(View.GONE);
        }
    }

    /** 单机模式：保证库里只有一条病人档案，没有就建一条默认的。 */
    private Patient ensureSinglePatient() {
        List<Patient> patients = repo.listPatients();
        if (!patients.isEmpty()) {
            return patients.get(0);
        }
        Patient p = new Patient("监护对象", "", 0, "01", "", "");
        p.id = repo.insertPatient(p);
        repo.insertOpLog("初始化档案", "单机模式自动创建病人档案");
        return p;
    }

    /** 进入页面时用最近 2 分钟已存记录补一段历史，避免波形从空白开始。 */
    private void seedTempWave() {
        long from = System.currentTimeMillis() - 2 * 60_000L;
        List<Measurement> recent = repo.listMeasurements(patientId, from, 0);
        for (Measurement m : recent) {
            if (m.hasTemperature()) {
                tempWave.addSample((float) m.temperature, m.ts);
            }
        }
    }

    private int severityColor(int severity) {
        switch (severity) {
            case 3:
                return Color.parseColor("#B71C1C");
            case 2:
                return Color.parseColor("#E53935");
            case 1:
                return Color.parseColor("#FB8C00");
            default:
                return Color.parseColor("#212121");
        }
    }

    // ==================== 备注 ====================

    /** 点击标题修改病人姓名与床号（单机模式只有这一条档案）。 */
    private void editProfile() {
        final Patient p = repo.findPatient(patientId);
        if (p == null) {
            return;
        }
        final EditText etName = new EditText(this);
        etName.setHint("姓名");
        etName.setText(p.name);

        final EditText etBed = new EditText(this);
        etBed.setHint("床号，如 01");
        etBed.setText(p.bedNo);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (getResources().getDisplayMetrics().density * 16);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(etName);
        box.addView(etBed);

        new AlertDialog.Builder(this)
                .setTitle("病人信息")
                .setView(box)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        p.name = etName.getText().toString().trim();
                        p.bedNo = etBed.getText().toString().trim();
                        repo.updatePatient(p);
                        repo.insertOpLog("修改病人信息", p.bedNo + " 床 " + p.name);
                        bedNo = p.bedNo;
                        String t = bedNo.isEmpty() ? p.name : bedNo + " 床 · " + p.name;
                        tvTitle.setText(t);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void addNote() {
        final Measurement latest = repo.latestMeasurement(patientId);
        if (latest == null) {
            return;
        }
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint("如：测量前刚运动、袖带偏松");
        input.setText(latest.note == null ? "" : latest.note);

        new AlertDialog.Builder(this)
                .setTitle("为本次测量添加备注")
                .setView(input)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        repo.updateMeasurementNote(latest.id, input.getText().toString().trim());
                        repo.insertOpLog("添加备注", bedNo + " 床测量 #" + latest.id);
                        refresh();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ==================== 蓝牙连接 ====================

    /** 测血压：已连接则下发启动/停止指令，未连接则生成一条模拟数据。 */
    private void onMeasureClicked() {
        if (!bluetooth.isConnected()) {
            bluetooth.simulateMeasure();
            Toast.makeText(this, "未连接设备，已生成一条模拟数据", Toast.LENGTH_SHORT).show();
            return;
        }
        if (bluetooth.isMeasuring()) {
            bluetooth.stopNibpMeasurement();
            cuffWave.stop();
            tvCuff.setText("已发送停止测量指令");
        } else {
            boolean ok = bluetooth.startNibpMeasurement();
            if (ok) {
                tvBp.setText("--/--");
                tvPulse.setText("--");
                tvCuff.setText("已启动测量，正在充气…");
                cuffWave.begin();
            } else {
                Toast.makeText(this, "指令发送失败，请重新连接设备", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openDevicePicker() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                != PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT_PERMISSION);
            return;
        }
        startActivityForResult(
                new Intent(this, BluetoothDeviceActivity.class), REQ_PICK_DEVICE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_BT_PERMISSION) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED) {
            startActivityForResult(
                    new Intent(this, BluetoothDeviceActivity.class), REQ_PICK_DEVICE);
        } else {
            Toast.makeText(this, "需要蓝牙权限才能连接实验箱", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_DEVICE || resultCode != RESULT_OK || data == null) {
            return;
        }
        String address = data.getStringExtra(BluetoothDeviceActivity.EXTRA_DEVICE_ADDRESS);
        if (address != null) {
            bluetooth.connect(address);
        }
    }

    // ==================== 蓝牙回调 ====================

    @Override
    public void onData(DeviceData data) {
        MeasurementService.record(this, patientId, bedNo, data, "");
        if (data.temperature > 0) {
            tempWave.addSample((float) data.temperature, data.ts);
        }
        cuffWave.finish(data.sbp, data.dbp,
                (int) VitalCalculator.meanArterialPressure(data.sbp, data.dbp), data.pulse);
        tvCuff.setText("测量完成，已保存记录");
        refresh();
    }

    /** 袖带压实测值：测量过程中持续刷新，能直观看到充气/放气。 */
    @Override
    public void onCuff(int cuffPres) {
        tvCuff.setText("袖带压 " + cuffPres + " mmHg（测量中…）");
        cuffWave.addSample(cuffPres);
    }

    /** 实时过程值：体温帧、血压结果 1 帧，只刷新显示、不落库。 */
    @Override
    public void onLive(double temperature, int sbp, int dbp, int pulse) {
        if (temperature > 0) {
            tvTemp.setText(String.format("%.1f", temperature));
            tempWave.addSample((float) temperature);
        }
        if (sbp > 0 && dbp > 0) {
            tvBp.setText(sbp + "/" + dbp);
        }
        if (pulse > 0) {
            tvPulse.setText(String.valueOf(pulse));
        }
        tvTime.setText("实时数据刷新中：本次测量尚未结束");
    }

    @Override
    public void onStateChange(int state, String message) {
        String text;
        switch (state) {
            case BluetoothService.STATE_CONNECTED:
                text = "设备：已连接 " + bluetooth.getDeviceName();
                break;
            case BluetoothService.STATE_DEMO:
                text = "设备：演示数据模式（未连接真实实验箱）";
                break;
            case BluetoothService.STATE_ERROR:
                text = "设备：" + message;
                break;
            case BluetoothService.STATE_CONNECTING:
                text = "设备：连接中…";
                break;
            default:
                text = "设备：未连接";
                break;
        }
        tvDevice.setText(text);
    }
}
