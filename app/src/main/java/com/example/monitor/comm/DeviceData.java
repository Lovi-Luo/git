package com.example.monitor.comm;

/** 业务层标准数据：屏蔽不同设备（蓝牙 / WiFi / 串口）的原始协议差异。 */
public class DeviceData {

    public double temperature;
    public int sbp;
    public int dbp;
    public int pulse;
    public long ts = System.currentTimeMillis();

    public DeviceData() {
    }

    public DeviceData(double temperature, int sbp, int dbp, int pulse) {
        this.temperature = temperature;
        this.sbp = sbp;
        this.dbp = dbp;
        this.pulse = pulse;
    }

    @Override
    public String toString() {
        return "T=" + temperature + "℃, BP=" + sbp + "/" + dbp + ", P=" + pulse;
    }
}
