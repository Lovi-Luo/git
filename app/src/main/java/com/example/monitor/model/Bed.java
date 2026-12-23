package com.example.monitor.model;

/** 床位视图对象：床位 + 病人 + 设备状态 + 最新一条测量，供多床总览直接渲染。 */
public class Bed {

    public long id;
    public String ward = "";
    public String bedNo = "";

    public long patientId;
    public String patientName = "";
    public String gender = "";
    public int age;

    /** 设备状态 */
    public boolean deviceOnline;
    public int battery;
    public int signal;

    /** 最新测量值（0 表示暂无数据） */
    public double temperature;
    public int sbp;
    public int dbp;
    public int pulse;
    public long lastTime;

    public String tempLevel = "";
    public String bpLevel = "";

    /** 该病人未处理的报警数 */
    public int unhandledAlerts;

    public boolean occupied() {
        return patientId > 0;
    }

    public boolean hasData() {
        return lastTime > 0;
    }
}
