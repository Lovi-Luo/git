package com.example.monitor.alarm;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.example.monitor.R;
import com.example.monitor.core.ConfigManager;
import com.example.monitor.core.JudgmentEngine;
import com.example.monitor.data.MonitorRepository;
import com.example.monitor.model.AlertRecord;
import com.example.monitor.model.Measurement;

import java.util.List;

/**
 * 报警引擎：阈值判断 + 连续异常过滤 + 复测提醒 + 通知下发。
 *
 * <p>规则：
 * <ol>
 *   <li>单次超标且达到「警告」级 → 立即报警</li>
 *   <li>仅「提示」级（如正常高值）→ 不报警，只记录判读结论</li>
 *   <li>连续 {@link ConfigManager#getConsecutiveCount()} 次超标 → 升级报警</li>
 *   <li>报警后按 {@link ConfigManager#getRetestMinutes()} 提示复测</li>
 * </ol>
 */
public class AlarmEngine {

    private static final String TAG = "AlarmEngine";
    private static final String CHANNEL_ID = "monitor_alarm";
    private static final String CHANNEL_NAME = "监护报警";

    /** 处理一条新测量：落库 → 判读 → 触发报警/提醒。返回触发的报警，未触发返回 null。 */
    public static AlertRecord handleMeasurement(Context context, Measurement m) {
        ConfigManager cfg = ConfigManager.get(context);
        MonitorRepository repo = MonitorRepository.get(context);

        int tempSeverity = JudgmentEngine.severityOfTemperature(m.tempLevel);
        int bpSeverity = JudgmentEngine.severityOfBloodPressure(m.bpLevel);
        int severity = Math.max(tempSeverity, bpSeverity);

        if (severity < 2) {
            return null;  // 正常 / 正常高值不报警
        }

        boolean consecutive = isConsecutiveAbnormal(repo, cfg, m);
        if (!consecutive && cfg.getConsecutiveCount() > 1) {
            // 未达到连续次数，先不报，避免单次波动误报
            Log.d(TAG, "单次超标但未达连续次数，暂不报警");
            return null;
        }

        AlertRecord alert = new AlertRecord();
        alert.patientId = m.patientId;
        alert.bedNo = m.bedNo;
        alert.ts = m.ts;
        alert.severity = severity;
        alert.type = tempSeverity >= bpSeverity ? AlertRecord.TYPE_TEMP : AlertRecord.TYPE_BP;
        alert.reason = buildReason(m, tempSeverity >= bpSeverity, cfg);
        alert.handled = false;

        repo.insertAlert(alert);
        notify(context, alert);
        scheduleRetestReminder(context, m);

        return alert;
    }

    private static boolean isConsecutiveAbnormal(MonitorRepository repo, ConfigManager cfg, Measurement current) {
        int need = cfg.getConsecutiveCount();
        if (need <= 1) {
            return true;
        }
        List<Measurement> recent = repo.listMeasurements(current.patientId, 0, 0);
        int abnormal = 0;
        for (Measurement m : recent) {
            boolean over = JudgmentEngine.severityOfTemperature(m.tempLevel) >= 2
                    || JudgmentEngine.severityOfBloodPressure(m.bpLevel) >= 2;
            if (over) {
                abnormal++;
            }
            if (abnormal >= need) {
                return true;
            }
        }
        return false;
    }

    private static String buildReason(Measurement m, boolean temperatureIssue, ConfigManager cfg) {
        if (temperatureIssue) {
            return String.format("%s 体温 %.1f℃，参考范围 %.1f~%.1f℃",
                    m.bedNo + "床", m.temperature, cfg.getTempLow(), cfg.getTempHigh());
        }
        return String.format("%s 血压 %d/%d mmHg（%s）", m.bedNo + "床", m.sbp, m.dbp, m.bpLevel);
    }

    // ==================== 通知 ====================

    public static void notify(Context context, AlertRecord alert) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("体温 / 血压超阈值的实时提醒");
            nm.createNotificationChannel(channel);
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(alert.type)
                .setContentText(alert.reason)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true);

        ConfigManager cfg = ConfigManager.get(context);
        if (cfg.isNotifyVibrateOn()) {
            builder.setVibrate(new long[]{0, 300, 200, 300});
        }
        if (cfg.isNotifySoundOn()) {
            builder.setDefaults(NotificationCompat.DEFAULT_SOUND);
        }

        try {
            nm.notify((int) (alert.ts % Integer.MAX_VALUE), builder.build());
        } catch (SecurityException e) {
            Log.w(TAG, "缺少通知权限", e);
        }
    }

    /** 复测提醒：简单用主线程延时实现；正式版应换成 AlarmManager 以便进程被杀后仍能提醒。 */
    private static void scheduleRetestReminder(final Context context, final Measurement m) {
        int minutes = ConfigManager.get(context).getRetestMinutes();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                AlertRecord reminder = new AlertRecord();
                reminder.patientId = m.patientId;
                reminder.bedNo = m.bedNo;
                reminder.ts = System.currentTimeMillis();
                reminder.type = AlertRecord.TYPE_RETEST;
                reminder.reason = m.bedNo + "床上次测量异常，请复测";
                reminder.severity = 1;
                MonitorRepository.get(context).insertAlert(reminder);
                AlarmEngine.notify(context, reminder);
            }
        }, minutes * 60_000L);
    }
}
