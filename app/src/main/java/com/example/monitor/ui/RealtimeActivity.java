package com.example.monitor.ui;

import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.monitor.R;
import com.example.monitor.comm.BluetoothService;
import com.example.monitor.comm.DeviceData;
import com.example.monitor.core.ConfigManager;
import com.example.monitor.core.JudgmentEngine;
import com.example.monitor.core.MeasurementService;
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
    private TrendChartView chart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_realtime);

        patientId = getIntent().getLongExtra(EXTRA_PATIENT_ID, 0);
        bedNo = getIntent().getStringExtra(EXTRA_BED_NO);
        if (bedNo == null) {
            bedNo = "";
        }

        repo = MonitorRepository.get(this);
        cfg = ConfigManager.get(this);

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
        chart = findViewById(R.id.chart);

        Patient p = repo.findPatient(patientId);
        String name = p == null ? "" : p.name;
        String title = bedNo + " 床 · " + name;
        if (p != null && p.age > 0) {
            title += "（" + p.gender + " " + p.age + " 岁）";
        }
        tvTitle.setText(title);
        setTitle(bedNo + " 床");

        Button btnRetest = findViewById(R.id.btnRetest);
        btnRetest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                bluetooth.simulateMeasure();   // 接真实设备后换成 sendCommand(启动测量)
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

        bluetooth = new BluetoothService();
        bluetooth.setListener(this);
        bluetooth.simulateMeasure();   // 进入页面先给一条演示数据，真实设备接入后删除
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

        long from = System.currentTimeMillis() - cfg.getTrendMinutes() * 60_000L;
        List<Measurement> trend = repo.listMeasurements(patientId, from, 0);
        chart.setData(trend);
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

    // ==================== 蓝牙回调 ====================

    @Override
    public void onData(DeviceData data) {
        MeasurementService.record(this, patientId, bedNo, data, "");
        refresh();
    }

    @Override
    public void onStateChange(int state, String message) {
        String text;
        switch (state) {
            case BluetoothService.STATE_CONNECTED:
                text = "设备：已连接";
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
