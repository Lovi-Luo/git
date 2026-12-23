package com.example.monitor.comm.proto;

/**
 * 解包后的业务字段提取（原厂逻辑，来源 com.leyutek.paramonitor.tool.ProParaBoardData）。
 *
 * <p>只保留本项目用到的体温与无创血压，其余模块做了删减，行为与原厂一致：
 * 体温 = 两个字节拼成整数再除以 10；血压 = 两个字节拼成整数 mmHg。
 */
public class ProParaBoardData extends PackUnpack {

    private static final float TEMP_MAX = 500;
    private static final float TEMP_MIN = 0;

    /** 体温：通道 1、通道 2 与导联状态 */
    private float mTemp1;
    private float mTemp2;
    private boolean mTemp1Lead;
    private boolean mTemp2Lead;

    /** 血压：袖带压、收缩压、舒张压、平均压、脉率 */
    private int mNIBPCuffPres;
    private int mNIBPSysPres;
    private int mNIBPDiaPres;
    private int mNIBPMapPres;
    private int mNIBPPulseRate;

    /** 血压测量结束标志 */
    private boolean mNIBPEnd;

    public ProParaBoardData() {
        mTemp1 = 0;
        mTemp2 = 0;
        mTemp1Lead = false;
        mTemp2Lead = false;
        mNIBPCuffPres = 0;
        mNIBPSysPres = 0;
        mNIBPDiaPres = 0;
        mNIBPMapPres = 0;
        mNIBPPulseRate = 0;
        mNIBPEnd = false;
    }

    public float getTemp1() {
        return mTemp1;
    }

    public float getTemp2() {
        return mTemp2;
    }

    public boolean getTemp1Lead() {
        return mTemp1Lead;
    }

    public int getNIBPCuffPres() {
        return mNIBPCuffPres;
    }

    public int getNIBPSysPres() {
        return mNIBPSysPres;
    }

    public int getNIBPDiaPres() {
        return mNIBPDiaPres;
    }

    public int getNIBPMapPres() {
        return mNIBPMapPres;
    }

    public int getNIBPPulseRate() {
        return mNIBPPulseRate;
    }

    public boolean isNIBPEnd() {
        return mNIBPEnd;
    }

    public void setIsNIBPEnd(boolean isNIBPEnd) {
        this.mNIBPEnd = isNIBPEnd;
    }

    /** 按模块 ID 分发一帧已解包的数据。 */
    public void proAllPara(int[] unpacked) {
        switch (unpacked[0]) {
            case MODULE_TEMP:
                if (unpacked[1] == DAT_TEMP_DATA) {
                    proTempData(unpacked);
                }
                break;
            case MODULE_NIBP:
                proNIBPPara(unpacked);
                break;
            default:
                break;
        }
    }

    /** 体温数据：状态字 + 两个通道的原始值（×10）。 */
    private void proTempData(int[] unpacked) {
        int data = unpacked[2];

        mTemp1Lead = (data & 0x01) != 1;
        mTemp2Lead = ((data >> 1) & 0x01) != 1;

        data = (unpacked[3] << 8) | unpacked[4];
        mTemp1 = (float) (data / 10.0);
        if (mTemp1 < TEMP_MIN) {
            mTemp1 = TEMP_MIN;
        }
        if (mTemp1 > TEMP_MAX) {
            mTemp1 = TEMP_MAX;
        }

        data = (unpacked[5] << 8) | unpacked[6];
        mTemp2 = (float) (data / 10.0);
        if (mTemp2 < TEMP_MIN) {
            mTemp2 = TEMP_MIN;
        }
        if (mTemp2 > TEMP_MAX) {
            mTemp2 = TEMP_MAX;
        }
    }

    private void proNIBPPara(int[] unpacked) {
        switch (unpacked[1]) {
            case DAT_NIBP_CUFPRE:
                mNIBPCuffPres = (unpacked[2] << 8) | unpacked[3];
                break;
            case DAT_NIBP_END:
                if (unpacked[3] != 0) {
                    mNIBPEnd = true;
                }
                break;
            case DAT_NIBP_RSLT1:
                mNIBPSysPres = (unpacked[2] << 8) | unpacked[3];
                mNIBPDiaPres = (unpacked[4] << 8) | unpacked[5];
                mNIBPMapPres = (unpacked[6] << 8) | unpacked[7];
                break;
            case DAT_NIBP_RSLT2:
                mNIBPPulseRate = (unpacked[2] << 8) | unpacked[3];
                mNIBPEnd = true;
                break;
            default:
                break;
        }
    }
}
