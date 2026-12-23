package com.example.monitor.core;

/**
 * 判读引擎：把原始数值翻译成临床分级结论。
 *
 * <p>只有这里能做「数值 → 结论」的转换，UI 与报警模块都调它，避免多处规则打架。
 */
public class JudgmentEngine {

    public static final String TEMP_LOW = "体温偏低";
    public static final String TEMP_NORMAL = "体温正常";
    public static final String TEMP_HIGH = "体温偏高";
    public static final String TEMP_CRITICAL = "体温危重";

    public static final String BP_LOW = "低血压";
    public static final String BP_NORMAL = "血压正常";
    public static final String BP_HIGH_NORMAL = "正常高值";
    public static final String BP_GRADE1 = "高血压1级";
    public static final String BP_GRADE2 = "高血压2级";
    public static final String BP_GRADE3 = "高血压3级";

    /** 体温分级。 */
    public static String judgeTemperature(double temp, ConfigManager cfg) {
        if (temp <= 0) {
            return "";
        }
        if (temp < cfg.getTempLow()) {
            return TEMP_LOW;
        }
        if (temp >= cfg.getTempCritical()) {
            return TEMP_CRITICAL;
        }
        if (temp > cfg.getTempHigh()) {
            return TEMP_HIGH;
        }
        return TEMP_NORMAL;
    }

    /**
     * 血压分级：按收缩压与舒张压分别定级，取两者中更严重的一级（临床惯例）。
     */
    public static String judgeBloodPressure(int sbp, int dbp, ConfigManager cfg) {
        if (sbp <= 0 || dbp <= 0) {
            return "";
        }
        if (sbp < cfg.getBpLowSbp() || dbp < cfg.getBpLowDbp()) {
            return BP_LOW;
        }
        int grade3Sbp = cfg.getSbpGrade2() + 20;   // 默认 180
        int grade3Dbp = cfg.getDbpGrade2() + 10;   // 默认 110

        if (sbp >= grade3Sbp || dbp >= grade3Dbp) {
            return BP_GRADE3;
        }
        if (sbp >= cfg.getSbpGrade2() || dbp >= cfg.getDbpGrade2()) {
            return BP_GRADE2;
        }
        if (sbp >= cfg.getSbpGrade1() || dbp >= cfg.getDbpGrade1()) {
            return BP_GRADE1;
        }
        if (sbp >= cfg.getSbpHighNormal() || dbp >= cfg.getDbpHighNormal()) {
            return BP_HIGH_NORMAL;
        }
        return BP_NORMAL;
    }

    /** 体温结论 → 严重程度（0 正常，1 提示，2 警告，3 危急）。 */
    public static int severityOfTemperature(String level) {
        if (TEMP_CRITICAL.equals(level)) {
            return 3;
        }
        if (TEMP_HIGH.equals(level) || TEMP_LOW.equals(level)) {
            return 2;
        }
        return 0;
    }

    /** 血压结论 → 严重程度。 */
    public static int severityOfBloodPressure(String level) {
        if (BP_GRADE3.equals(level)) {
            return 3;
        }
        if (BP_GRADE2.equals(level) || BP_LOW.equals(level)) {
            return 2;
        }
        if (BP_GRADE1.equals(level)) {
            return 2;
        }
        if (BP_HIGH_NORMAL.equals(level)) {
            return 1;
        }
        return 0;
    }

    /** 综合严重程度：取体温与血压里更严重的一项，用于多床总览配色与排序。 */
    public static int overallSeverity(String tempLevel, String bpLevel) {
        return Math.max(severityOfTemperature(tempLevel), severityOfBloodPressure(bpLevel));
    }

    /** 是否属于需要报警（超过提示级）。 */
    public static boolean needAlert(String level) {
        return severityOfTemperature(level) >= 2 || severityOfBloodPressure(level) >= 2;
    }
}
