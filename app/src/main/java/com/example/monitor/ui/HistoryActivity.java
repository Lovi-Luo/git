package com.example.monitor.ui;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.LinearLayout;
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

    /** 多选操作条 */
    private LinearLayout llSelectBar;
    private TextView tvSelectCount;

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
        llSelectBar = findViewById(R.id.llSelectBar);
        tvSelectCount = findViewById(R.id.tvSelectCount);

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
        findViewById(R.id.btnClearAll).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClearAll();
            }
        });
        findViewById(R.id.btnSelectAll).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                adapter.selectAll();
                updateSelectBar();
            }
        });
        findViewById(R.id.btnCancelSelect).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitSelection();
            }
        });
        findViewById(R.id.btnDeleteSelected).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDeleteSelected();
            }
        });

        // 长按进入多选，之后单击勾选/取消（微信选聊天记录的手感）
        lvHistory.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                if (!adapter.isSelectionMode()) {
                    adapter.setSelectionMode(true);
                }
                adapter.toggle(adapter.getItem(position).id);
                updateSelectBar();
                return true;
            }
        });
        lvHistory.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Measurement m = adapter.getItem(position);
                if (adapter.isSelectionMode()) {
                    adapter.toggle(m.id);
                    updateSelectBar();
                } else {
                    showDetail(m);
                }
            }
        });

        load();
    }

    // ==================== 多选与删除 ====================

    private void updateSelectBar() {
        int count = adapter.selectedCount();
        boolean selecting = adapter.isSelectionMode();
        llSelectBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        tvSelectCount.setText("已选择 " + count + " 项");
        setTitle(selecting ? "已选择 " + count + " 项" : buildTitle());
        Button del = findViewById(R.id.btnDeleteSelected);
        del.setEnabled(count > 0);
        del.setAlpha(count > 0 ? 1f : 0.4f);
    }

    private String buildTitle() {
        Patient p = repo.findPatient(patientId);
        return (p == null ? bedNo : bedNo + " 床 · " + p.name) + " 历史";
    }

    private void exitSelection() {
        adapter.setSelectionMode(false);
        updateSelectBar();
    }

    @Override
    public void onBackPressed() {
        if (adapter != null && adapter.isSelectionMode()) {
            exitSelection();
            return;
        }
        super.onBackPressed();
    }

    private void confirmDeleteSelected() {
        final int count = adapter.selectedCount();
        if (count == 0) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("删除记录")
                .setMessage("确定删除选中的 " + count + " 条记录？删除后无法恢复。")
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (Long id : adapter.getSelected()) {
                            repo.deleteMeasurement(id);
                        }
                        repo.insertOpLog("删除测量记录", "批量删除 " + count + " 条");
                        exitSelection();
                        load();
                        Toast.makeText(HistoryActivity.this, "已删除 " + count + " 条记录",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmClearAll() {
        final List<Measurement> list = repo.listMeasurements(patientId, 0, 0);
        if (list.isEmpty()) {
            Toast.makeText(this, "暂无记录可清除", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("清除全部记录")
                .setMessage("将删除该病人的全部 " + list.size() + " 条测量记录，且无法恢复。是否继续？")
                .setPositiveButton("全部清除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (Measurement m : list) {
                            repo.deleteMeasurement(m.id);
                        }
                        repo.insertOpLog("清除全部记录", "删除 " + list.size() + " 条");
                        exitSelection();
                        load();
                        Toast.makeText(HistoryActivity.this,
                                "已清除 " + list.size() + " 条记录", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 非多选状态下单击记录：查看完整详情。 */
    private void showDetail(Measurement m) {
        String note = (m.note == null || m.note.isEmpty()) ? "无" : m.note;
        String msg = "时间：" + com.example.monitor.util.Fmt.full(m.ts)
                + "\n体温：" + (m.hasTemperature() ? String.format(Locale.CHINA, "%.1f℃", m.temperature) : "--")
                + "（" + (m.tempLevel.isEmpty() ? "--" : m.tempLevel) + "）"
                + "\n血压：" + (m.hasBloodPressure() ? m.sbp + "/" + m.dbp + " mmHg" : "--")
                + "（" + (m.bpLevel.isEmpty() ? "--" : m.bpLevel) + "）"
                + "\n脉搏：" + (m.pulse > 0 ? m.pulse + " 次/分" : "--")
                + "\n脉压：" + m.pulsePressure + " · MAP " + String.format(Locale.CHINA, "%.0f", m.map)
                + "\n备注：" + note;
        new AlertDialog.Builder(this)
                .setTitle("测量详情")
                .setMessage(msg)
                .setPositiveButton("关闭", null)
                .show();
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
