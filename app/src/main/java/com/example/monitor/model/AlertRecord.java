package com.example.monitor.model;

/** 报警 / 提醒记录。 */
public class AlertRecord {

    public static final String TYPE_TEMP = "体温报警";
    public static final String TYPE_BP = "血压报警";
    public static final String TYPE_PULSE = "脉搏报警";
    public static final String TYPE_RETEST = "复测提醒";

    public long id;
    public long patientId;
    public String bedNo = "";
    public long ts;

    /** 报警类型：见上方常量 */
    public String type = "";
    /** 触发原因，如「收缩压 168 超出 1 级阈值」 */
    public String reason = "";

    public boolean handled;
    public String handleNote = "";

    /** 严重程度 1=提示 2=警告 3=危急，用于排序置顶 */
    public int severity = 1;
}
