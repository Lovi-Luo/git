package com.example.monitor.comm.proto;

/**
 * 实验箱串口/蓝牙协议的解包器（原厂逻辑，来源 com.leyutek.paramonitor.tool.PackUnpack）。
 *
 * <p>帧格式固定 10 字节：
 * <pre>
 * buf[0]     模块ID（&lt;0x80）
 * buf[1]     数据头（其余字节最高位的压缩位）
 * buf[2]     二级ID
 * buf[3..8]  6 字节数据
 * buf[9]     校验和
 * </pre>
 * 除模块 ID 外，每个字节的最高位都被置 1 用于帧同步，解包时由数据头还原。
 */
public class PackUnpack {

    /** 模块 ID：系统信息、心电、呼吸、体温、血氧、无创血压。 */
    public static final int MODULE_SYS = 0x01;
    public static final int MODULE_ECG = 0x10;
    public static final int MODULE_RESP = 0x11;
    public static final int MODULE_TEMP = 0x12;
    public static final int MODULE_SPO2 = 0x13;
    public static final int MODULE_NIBP = 0x14;

    /** 体温二级 ID */
    public static final int DAT_TEMP_DATA = 0x02;

    /** 血压二级 ID */
    public static final int DAT_NIBP_CUFPRE = 0x02;
    public static final int DAT_NIBP_END = 0x03;
    public static final int DAT_NIBP_RSLT1 = 0x04;
    public static final int DAT_NIBP_RSLT2 = 0x05;

    /** 呼吸二级 ID */
    public static final int DAT_RESP_WAVE = 0x02;
    public static final int DAT_RESP_RR = 0x03;

    /** 血氧二级 ID */
    public static final int DAT_SPO2_WAVE = 0x02;
    public static final int DAT_SPO2_DATA = 0x03;

    /** 心电二级 ID */
    public static final int DAT_ECG_WAVE = 0x02;
    public static final int DAT_ECG_LEAD = 0x03;
    public static final int DAT_ECG_HR = 0x04;

    private static int sPackLen;
    private static boolean sGotModID;
    private static int sRestByte;

    private final int[] mPackBuf = new int[10];

    public PackUnpack() {
        for (int i = 0; i < 10; i++) {
            mPackBuf[i] = 0;
        }
        sPackLen = 0;
        sGotModID = false;
        sRestByte = 0;
    }

    /** 取最近一次解包成功的结果，有效内容在 [0..7]。 */
    public int[] getUnpackResult() {
        return mPackBuf;
    }

    /**
     * 打包一条下行指令：调用前把 packet[0] 设为模块 ID、packet[1] 设为二级 ID，
     * 其余位留 0，本方法会补齐数据头与校验和。
     */
    public void packData(int[] packet) {
        if (packet[0] < 0x80 && packet.length == 10) {
            packWithCheckSum(packet);
        }
    }

    private void packWithCheckSum(int[] packet) {
        int dataHead = 0;
        int checkSum = packet[0];

        for (int i = 8; i > 1; i--) {
            dataHead <<= 1;
            packet[i] = ((packet[i - 1]) | 0x80);
            checkSum += packet[i];
            dataHead |= (((packet[i - 1]) & 0x80) >> 7);
        }
        packet[1] = (dataHead | 0x80);
        checkSum += packet[1];
        packet[9] = ((checkSum | 0x80) & 0x0FF);
    }

    /**
     * 逐字节喂入数据流，凑满一帧并校验通过时返回 true。
     *
     * @param data 单字节（0~255，需先做 &amp; 0xFF）
     */
    public boolean unpackData(int data) {
        boolean findPack = false;

        if (sGotModID) {
            if (data >= 0x80) {
                mPackBuf[sPackLen] = data;
                sPackLen++;
                sRestByte--;
                if (sRestByte <= 0 && sPackLen == 10) {
                    findPack = unpackWithCheckSum(mPackBuf);
                    sGotModID = false;
                }
            } else {
                sGotModID = false;
            }
        } else if (data < 0x80) {
            sRestByte = 9;
            sPackLen = 1;
            mPackBuf[0] = data;
            sGotModID = true;
        }
        return findPack;
    }

    private boolean unpackWithCheckSum(int[] packet) {
        int dataHead;
        int checkSum;

        checkSum = packet[0];
        dataHead = packet[1];
        checkSum += dataHead;

        for (int i = 1; i < 8; i++) {
            checkSum += packet[i + 1];
            packet[i] = ((packet[i + 1] & 0x7F) | ((dataHead & 0x01) << 7));
            dataHead >>= 1;
        }
        return (checkSum & 0x7F) == ((packet[9]) & 0x7F);
    }
}
