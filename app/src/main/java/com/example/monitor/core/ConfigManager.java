package com.example.monitor.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 全局配置中心：阈值、规则参数、系统开关。
 *
 * <p>所有模块必须从这里取阈值，禁止在业务代码里硬编码数字，保证「全院一套口径」。
 * 默认值参考中国高血压防治指南分级与成人腋温参考范围，可在设置页修改。
 */
public class ConfigManager {

    private static final String PREF = "monitor_config";

    // ===== 体温 =====
    private static final String K_TEMP_LOW = "temp_low";
    private static final String K_TEMP_HIGH = "temp_high";
    private static final String K_TEMP_CRITICAL = "temp_critical";

    // ===== 血压 =====
    private static final String K_SBP_HIGH_NORMAL = "sbp_high_normal";
    private static final String K_SBP_GRADE1 = "sbp_grade1";
    private static final String K_SBP_GRADE2 = "sbp_grade2";
    private static final String K_DBP_HIGH_NORMAL = "dbp_high_normal";
    private static final String K_DBP_GRADE1 = "dbp_grade1";
    private static final String K_DBP_GRADE2 = "dbp_grade2";
    private static final String K_BP_LOW_SBP = "bp_low_sbp";
    private static final String K_BP_LOW_DBP = "bp_low_dbp";

    // ===== 脉搏 =====
    private static final String K_PULSE_LOW = "pulse_low";
    private static final String K_PULSE_HIGH = "pulse_high";

    // ===== 业务规则 =====
    private static final String K_CONSECUTIVE = "consecutive_count";
    private static final String K_RETEST_MINUTES = "retest_minutes";
    private static final String K_TREND_MINUTES = "trend_minutes";
    private static final String K_NOTIFY_SOUND = "notify_sound";
    private static final String K_NOTIFY_VIBRATE = "notify_vibrate";

    private final SharedPreferences sp;

    private static ConfigManager instance;

    private ConfigManager(Context context) {
        this.sp = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static synchronized ConfigManager get(Context context) {
        if (instance == null) {
            instance = new ConfigManager(context);
        }
        return instance;
    }

    // ==================== 体温 ====================

    public float getTempLow() {
        return sp.getFloat(K_TEMP_LOW, 36.0f);
    }

    public float getTempHigh() {
        return sp.getFloat(K_TEMP_HIGH, 37.3f);
    }

    public float getTempCritical() {
        return sp.getFloat(K_TEMP_CRITICAL, 39.0f);
    }

    public void setTempRange(float low, float high, float critical) {
        sp.edit().putFloat(K_TEMP_LOW, low).putFloat(K_TEMP_HIGH, high)
                .putFloat(K_TEMP_CRITICAL, critical).apply();
    }

    // ==================== 血压 ====================

    public int getSbpHighNormal() {
        return sp.getInt(K_SBP_HIGH_NORMAL, 130);
    }

    public int getSbpGrade1() {
        return sp.getInt(K_SBP_GRADE1, 140);
    }

    public int getSbpGrade2() {
        return sp.getInt(K_SBP_GRADE2, 160);
    }

    public int getDbpHighNormal() {
        return sp.getInt(K_DBP_HIGH_NORMAL, 85);
    }

    public int getDbpGrade1() {
        return sp.getInt(K_DBP_GRADE1, 90);
    }

    public int getDbpGrade2() {
        return sp.getInt(K_DBP_GRADE2, 100);
    }

    public int getBpLowSbp() {
        return sp.getInt(K_BP_LOW_SBP, 90);
    }

    public int getBpLowDbp() {
        return sp.getInt(K_BP_LOW_DBP, 60);
    }

    public void setBloodPressureThresholds(int sbpHighNormal, int sbpGrade1, int sbpGrade2,
                                          int dbpHighNormal, int dbpGrade1, int dbpGrade2) {
        sp.edit()
                .putInt(K_SBP_HIGH_NORMAL, sbpHighNormal)
                .putInt(K_SBP_GRADE1, sbpGrade1)
                .putInt(K_SBP_GRADE2, sbpGrade2)
                .putInt(K_DBP_HIGH_NORMAL, dbpHighNormal)
                .putInt(K_DBP_GRADE1, dbpGrade1)
                .putInt(K_DBP_GRADE2, dbpGrade2)
                .apply();
    }

    // ==================== 脉搏 ====================

    public int getPulseLow() {
        return sp.getInt(K_PULSE_LOW, 60);
    }

    public int getPulseHigh() {
        return sp.getInt(K_PULSE_HIGH, 100);
    }

    public void setPulseRange(int low, int high) {
        sp.edit().putInt(K_PULSE_LOW, low).putInt(K_PULSE_HIGH, high).apply();
    }

    // ==================== 业务规则 ====================

    /** 连续多少次超标才触发报警，用于过滤单次波动。 */
    public int getConsecutiveCount() {
        return sp.getInt(K_CONSECUTIVE, 3);
    }

    public void setConsecutiveCount(int n) {
        sp.edit().putInt(K_CONSECUTIVE, Math.max(1, n)).apply();
    }

    /** 异常后多少分钟提示复测。 */
    public int getRetestMinutes() {
        return sp.getInt(K_RETEST_MINUTES, 5);
    }

    public void setRetestMinutes(int minutes) {
        sp.edit().putInt(K_RETEST_MINUTES, Math.max(1, minutes)).apply();
    }

    /** 实时趋势图默认展示时长（分钟）。 */
    public int getTrendMinutes() {
        return sp.getInt(K_TREND_MINUTES, 60);
    }

    public void setTrendMinutes(int minutes) {
        sp.edit().putInt(K_TREND_MINUTES, Math.max(5, minutes)).apply();
    }

    public boolean isNotifySoundOn() {
        return sp.getBoolean(K_NOTIFY_SOUND, true);
    }

    public boolean isNotifyVibrateOn() {
        return sp.getBoolean(K_NOTIFY_VIBRATE, true);
    }

    public void setNotify(boolean sound, boolean vibrate) {
        sp.edit().putBoolean(K_NOTIFY_SOUND, sound).putBoolean(K_NOTIFY_VIBRATE, vibrate).apply();
    }

    /** 一键恢复默认阈值与规则。 */
    public void resetToDefaults() {
        sp.edit().clear().apply();
    }
}
