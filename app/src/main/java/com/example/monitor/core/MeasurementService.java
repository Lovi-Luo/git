package com.example.monitor.core;

import android.content.Context;

import com.example.monitor.alarm.AlarmEngine;
import com.example.monitor.comm.DeviceData;
import com.example.monitor.data.MonitorRepository;
import com.example.monitor.model.Measurement;

/**
 * 测量数据编排服务：设备数据进来后的唯一入口。
 *
 * <p>固定顺序：衍生计算 → 分级判读 → 落库 → 报警判定。
 * 任何数据源（蓝牙 / 演示 / 手工录入）都必须走这里，保证口径一致。
 */
public class MeasurementService {

    /** 处理一条设备数据，返回已落库的测量记录。 */
    public static Measurement record(Context context, long patientId, String bedNo,
                                     DeviceData data, String note) {
        ConfigManager cfg = ConfigManager.get(context);

        Measurement m = new Measurement();
        m.patientId = patientId;
        m.bedNo = bedNo;
        m.ts = data.ts;
        m.temperature = data.temperature;
        m.sbp = data.sbp;
        m.dbp = data.dbp;
        m.pulse = data.pulse;
        m.note = note == null ? "" : note;

        // 辅助计算
        if (m.hasBloodPressure()) {
            m.pulsePressure = VitalCalculator.pulsePressure(m.sbp, m.dbp);
            m.map = VitalCalculator.meanArterialPressure(m.sbp, m.dbp);
        }
        // 自动判读
        m.tempLevel = JudgmentEngine.judgeTemperature(m.temperature, cfg);
        m.bpLevel = JudgmentEngine.judgeBloodPressure(m.sbp, m.dbp, cfg);

        MonitorRepository.get(context).insertMeasurement(m);

        // 报警规则
        AlarmEngine.handleMeasurement(context, m);
        return m;
    }
}
