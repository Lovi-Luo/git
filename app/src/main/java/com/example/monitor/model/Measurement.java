package com.example.monitor.model;

/** 单次测量记录：一次蓝牙测量产生的全部数据与判读结论。 */
public class Measurement {

    public long id;
    public long patientId;
    public String bedNo = "";
    /** 测量时间戳（毫秒） */
    public long ts;
    public double temperature;
    public int sbp;
    public int dbp;
    public int pulse;

    /** 衍生指标：脉压 */
    public int pulsePressure;
    /** 衍生指标：平均动脉压 */
    public double map;

    /** 判读结论 */
    public String tempLevel = "";
    public String bpLevel = "";

    public String note = "";

    public boolean hasTemperature() {
        return temperature > 0;
    }

    public boolean hasBloodPressure() {
        return sbp > 0 && dbp > 0;
    }
}
