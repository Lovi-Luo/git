package com.example.monitor.ui;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.monitor.R;
import com.example.monitor.core.ConfigManager;
import com.example.monitor.data.MonitorRepository;

/** 配置管理：所有阈值与规则参数集中在此，保存后全局生效。 */
public class SettingsActivity extends AppCompatActivity {

    private ConfigManager cfg;

    private EditText etTempLow, etTempHigh, etTempCritical;
    private EditText etSbpHighNormal, etSbpGrade1, etSbpGrade2;
    private EditText etDbpHighNormal, etDbpGrade1, etDbpGrade2;
    private EditText etPulseLow, etPulseHigh;
    private EditText etConsecutive, etRetest, etTrend;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        setTitle("阈值与规则配置");

        cfg = ConfigManager.get(this);

        etTempLow = findViewById(R.id.etTempLow);
        etTempHigh = findViewById(R.id.etTempHigh);
        etTempCritical = findViewById(R.id.etTempCritical);
        etSbpHighNormal = findViewById(R.id.etSbpHighNormal);
        etSbpGrade1 = findViewById(R.id.etSbpGrade1);
        etSbpGrade2 = findViewById(R.id.etSbpGrade2);
        etDbpHighNormal = findViewById(R.id.etDbpHighNormal);
        etDbpGrade1 = findViewById(R.id.etDbpGrade1);
        etDbpGrade2 = findViewById(R.id.etDbpGrade2);
        etPulseLow = findViewById(R.id.etPulseLow);
        etPulseHigh = findViewById(R.id.etPulseHigh);
        etConsecutive = findViewById(R.id.etConsecutive);
        etRetest = findViewById(R.id.etRetest);
        etTrend = findViewById(R.id.etTrend);

        fillValues();

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        findViewById(R.id.btnReset).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("恢复默认？")
                        .setMessage("将把全部阈值与规则参数还原为内置默认值，历史数据不受影响。")
                        .setPositiveButton("恢复", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                cfg.resetToDefaults();
                                MonitorRepository.get(SettingsActivity.this)
                                        .insertOpLog("恢复默认配置", "全部阈值与规则");
                                fillValues();
                                Toast.makeText(SettingsActivity.this, "已恢复默认", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
    }

    private void fillValues() {
        etTempLow.setText(String.valueOf(cfg.getTempLow()));
        etTempHigh.setText(String.valueOf(cfg.getTempHigh()));
        etTempCritical.setText(String.valueOf(cfg.getTempCritical()));
        etSbpHighNormal.setText(String.valueOf(cfg.getSbpHighNormal()));
        etSbpGrade1.setText(String.valueOf(cfg.getSbpGrade1()));
        etSbpGrade2.setText(String.valueOf(cfg.getSbpGrade2()));
        etDbpHighNormal.setText(String.valueOf(cfg.getDbpHighNormal()));
        etDbpGrade1.setText(String.valueOf(cfg.getDbpGrade1()));
        etDbpGrade2.setText(String.valueOf(cfg.getDbpGrade2()));
        etPulseLow.setText(String.valueOf(cfg.getPulseLow()));
        etPulseHigh.setText(String.valueOf(cfg.getPulseHigh()));
        etConsecutive.setText(String.valueOf(cfg.getConsecutiveCount()));
        etRetest.setText(String.valueOf(cfg.getRetestMinutes()));
        etTrend.setText(String.valueOf(cfg.getTrendMinutes()));
    }

    private void save() {
        try {
            float tempLow = parseFloat(etTempLow);
            float tempHigh = parseFloat(etTempHigh);
            float tempCritical = parseFloat(etTempCritical);
            if (tempLow >= tempHigh || tempHigh >= tempCritical) {
                toast("体温阈值必须满足：低限 < 高限 < 危重线");
                return;
            }

            int sbpHighNormal = parseInt(etSbpHighNormal);
            int sbpGrade1 = parseInt(etSbpGrade1);
            int sbpGrade2 = parseInt(etSbpGrade2);
            int dbpHighNormal = parseInt(etDbpHighNormal);
            int dbpGrade1 = parseInt(etDbpGrade1);
            int dbpGrade2 = parseInt(etDbpGrade2);
            if (!(sbpHighNormal < sbpGrade1 && sbpGrade1 < sbpGrade2)) {
                toast("收缩压阈值必须递增：正常高值 < 1 级 < 2 级");
                return;
            }
            if (!(dbpHighNormal < dbpGrade1 && dbpGrade1 < dbpGrade2)) {
                toast("舒张压阈值必须递增：正常高值 < 1 级 < 2 级");
                return;
            }

            int pulseLow = parseInt(etPulseLow);
            int pulseHigh = parseInt(etPulseHigh);
            if (pulseLow >= pulseHigh) {
                toast("脉搏低限必须小于高限");
                return;
            }

            cfg.setTempRange(tempLow, tempHigh, tempCritical);
            cfg.setBloodPressureThresholds(sbpHighNormal, sbpGrade1, sbpGrade2,
                    dbpHighNormal, dbpGrade1, dbpGrade2);
            cfg.setPulseRange(pulseLow, pulseHigh);
            cfg.setConsecutiveCount(parseInt(etConsecutive));
            cfg.setRetestMinutes(parseInt(etRetest));
            cfg.setTrendMinutes(parseInt(etTrend));

            MonitorRepository.get(this).insertOpLog("修改配置", "阈值与规则参数已更新");
            toast("已保存，新阈值对之后的测量生效");
            finish();
        } catch (NumberFormatException e) {
            toast("有输入项不是有效数字，请检查");
        }
    }

    private float parseFloat(EditText et) {
        return Float.parseFloat(et.getText().toString().trim());
    }

    private int parseInt(EditText et) {
        return Integer.parseInt(et.getText().toString().trim());
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
