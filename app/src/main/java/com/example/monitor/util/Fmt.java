package com.example.monitor.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 时间格式化工具：全局统一，避免各页面各写一套格式。 */
public final class Fmt {

    private Fmt() {
    }

    public static String time(long ts) {
        return new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date(ts));
    }

    public static String dateTime(long ts) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ts));
    }

    public static String full(long ts) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(ts));
    }

    public static String date(long ts) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date(ts));
    }

    /** 「刚刚 / 3 分钟前 / 2 小时前」，用于多床总览显示数据新鲜度。 */
    public static String ago(long ts) {
        if (ts <= 0) {
            return "无数据";
        }
        long diff = System.currentTimeMillis() - ts;
        if (diff < 60_000L) {
            return "刚刚";
        }
        if (diff < 3_600_000L) {
            return (diff / 60_000L) + " 分钟前";
        }
        if (diff < 86_400_000L) {
            return (diff / 3_600_000L) + " 小时前";
        }
        return (diff / 86_400_000L) + " 天前";
    }
}
