package com.example.monitor.core;

import com.example.monitor.model.Measurement;

import java.util.List;

/**
 * 辅助计算中心：脉压、平均动脉压、周期统计。
 *
 * <p>纯函数、无 Android 依赖、无数据库依赖，单测友好，全应用共用一套算法。
 */
public class VitalCalculator {

    /** 脉压 = 收缩压 − 舒张压。 */
    public static int pulsePressure(int sbp, int dbp) {
        return Math.max(0, sbp - dbp);
    }

    /** 平均动脉压 MAP = 舒张压 + 1/3 × 脉压。 */
    public static double meanArterialPressure(int sbp, int dbp) {
        return dbp + (sbp - dbp) / 3.0;
    }

    // ==================== 周期统计 ====================

    public static double meanTemperature(List<Measurement> list) {
        double sum = 0;
        int n = 0;
        for (Measurement m : list) {
            if (m.temperature > 0) {
                sum += m.temperature;
                n++;
            }
        }
        return n == 0 ? 0 : sum / n;
    }

    public static int meanSbp(List<Measurement> list) {
        long sum = 0;
        int n = 0;
        for (Measurement m : list) {
            if (m.sbp > 0) {
                sum += m.sbp;
                n++;
            }
        }
        return n == 0 ? 0 : (int) Math.round(sum / (double) n);
    }

    public static int meanDbp(List<Measurement> list) {
        long sum = 0;
        int n = 0;
        for (Measurement m : list) {
            if (m.dbp > 0) {
                sum += m.dbp;
                n++;
            }
        }
        return n == 0 ? 0 : (int) Math.round(sum / (double) n);
    }

    public static double maxTemperature(List<Measurement> list) {
        double max = 0;
        for (Measurement m : list) {
            max = Math.max(max, m.temperature);
        }
        return max;
    }

    public static double minTemperature(List<Measurement> list) {
        double min = Double.MAX_VALUE;
        for (Measurement m : list) {
            if (m.temperature > 0) {
                min = Math.min(min, m.temperature);
            }
        }
        return min == Double.MAX_VALUE ? 0 : min;
    }

    public static int maxSbp(List<Measurement> list) {
        int max = 0;
        for (Measurement m : list) {
            max = Math.max(max, m.sbp);
        }
        return max;
    }

    public static int minSbp(List<Measurement> list) {
        int min = Integer.MAX_VALUE;
        for (Measurement m : list) {
            if (m.sbp > 0) {
                min = Math.min(min, m.sbp);
            }
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    /** 超阈值次数：体温或血压任一超限即计一次。 */
    public static int overThresholdCount(List<Measurement> list, ConfigManager cfg) {
        int count = 0;
        for (Measurement m : list) {
            boolean tempOver = m.temperature > cfg.getTempHigh() || (m.temperature > 0 && m.temperature < cfg.getTempLow());
            boolean bpOver = m.sbp >= cfg.getSbpGrade1() || m.dbp >= cfg.getDbpGrade1();
            if (tempOver || bpOver) {
                count++;
            }
        }
        return count;
    }

    /**
     * 异常持续时长（分钟）：从第一条异常到最后一条异常的时间跨度。
     * 列表需按时间正序传入。
     */
    public static long abnormalDurationMinutes(List<Measurement> list, ConfigManager cfg) {
        long first = 0;
        long last = 0;
        for (Measurement m : list) {
            boolean abnormal = m.temperature > cfg.getTempHigh()
                    || m.sbp >= cfg.getSbpGrade1()
                    || m.dbp >= cfg.getDbpGrade1();
            if (abnormal) {
                if (first == 0) {
                    first = m.ts;
                }
                last = m.ts;
            }
        }
        if (first == 0 || last <= first) {
            return 0;
        }
        return (last - first) / 60000L;
    }
}
