package com.example.monitor.ui;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.monitor.R;
import com.example.monitor.core.ConfigManager;
import com.example.monitor.core.VitalCalculator;
import com.example.monitor.data.MonitorRepository;
import com.example.monitor.model.Measurement;
import com.example.monitor.model.Patient;
import com.example.monitor.util.PdfReportGenerator;

import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * 历史记录与报告：列表 + 统计概览 + 一键生成 PDF。
 *
 * <p>后续可在此加日期范围筛选、趋势图与批量删除。
 */
public class HistoryActivity extends AppCompatActivity {

    public static final String EXTRA_PATIENT_ID = "patient_id";
    public static final String EXTRA_BED_NO = "bed_no";

    private long patientId;
    private String bedNo = "";

    private MonitorRepository repo;
    private ConfigManager cfg;
    private MeasurementAdapter adapter;
    private TextView tvStats;
    private TextView tvEmpty;
    private ListView lvHistory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        patientId = getIntent().getLongExtra(EXTRA_PATIENT_ID, 0);
        String extraBed = getIntent().getStringExtra(EXTRA_BED_NO);
        bedNo = extraBed == null ? "" : extraBed;

        repo = MonitorRepository.get(this);
        cfg = ConfigManager.get(this);

        tvStats = findViewById(R.id.tvStats);
        tvEmpty = findViewById(R.id.tvEmpty);
        lvHistory = findViewById(R.id.lvHistory);

        Patient p = repo.findPatient(patientId);
        setTitle((p == null ? bedNo : bedNo + " 床 · " + p.name) + " 历史");

        adapter = new MeasurementAdapter(this);
        lvHistory.setAdapter(adapter);

        findViewById(R.id.btnPdf).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportPdf();
            }
        });

        load();
    }

    private void load() {
        List<Measurement> list = repo.listMeasurements(patientId, 0, 0);
        adapter.setItems(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        lvHistory.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
        tvStats.setText(buildStats(list));
    }

    private String buildStats(List<Measurement> list) {
        if (list.isEmpty()) {
            return "统计：暂无数据";
        }
        int overCount = VitalCalculator.overThresholdCount(list, cfg);
        long duration = VitalCalculator.abnormalDurationMinutes(list, cfg);
        return String.format(Locale.CHINA,
                "共 %d 次测量｜超阈值 %d 次｜异常持续约 %d 分钟\n"
                        + "体温 均值 %.1f℃ / 最高 %.1f℃    血压 均值 %d/%d mmHg",
                list.size(), overCount, duration,
                VitalCalculator.meanTemperature(list),
                VitalCalculator.maxTemperature(list),
                VitalCalculator.meanSbp(list),
                VitalCalculator.meanDbp(list));
    }

    private void exportPdf() {
        Patient p = repo.findPatient(patientId);
        if (p == null) {
            Toast.makeText(this, "病人信息缺失", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<Measurement> list = repo.listMeasurements(patientId, 0, 0);
        if (list.isEmpty()) {
            Toast.makeText(this, "没有可导出的记录", Toast.LENGTH_SHORT).show();
            return;
        }
        long from = list.get(list.size() - 1).ts;
        long to = list.get(0).ts;

        Toast.makeText(this, "正在生成 PDF…", Toast.LENGTH_SHORT).show();
        PdfReportGenerator.generate(this, p, list, from, to, new PdfReportGenerator.Callback() {
            @Override
            public void onSuccess(final File file) {
                repo.insertOpLog("导出报告", file.getAbsolutePath());
                new AlertDialog.Builder(HistoryActivity.this)
                        .setTitle("报告已生成")
                        .setMessage(file.getAbsolutePath())
                        .setPositiveButton("好", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                Toast.makeText(HistoryActivity.this, "文件已保存到应用文档目录",
                                        Toast.LENGTH_LONG).show();
                            }
                        })
                        .show();
            }

            @Override
            public void onFailure(String message) {
                Toast.makeText(HistoryActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }
}
