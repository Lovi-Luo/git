package com.example.monitor.comm;

/**
 * 通用帧解析器（占位实现，等真实协议替换）。
 *
 * <p>帧格式约定：
 * <pre>
 *  | 0xAA | 0x55 | LEN | TYPE | PAYLOAD(LEN 字节) | CS |
 *  CS = (LEN + TYPE + PAYLOAD 各字节求和) &amp; 0xFF
 * </pre>
 * TYPE = 0x01 表示一次测量数据，PAYLOAD 6 字节：
 * <pre>
 *  [0..1] 体温 × 10，小端 short（如 365 表示 36.5℃）
 *  [2]    收缩压 mmHg
 *  [3]    舒张压 mmHg
 *  [4]    脉搏 次/分
 *  [5]    状态位（bit0 体温有效，bit1 血压有效）
 * </pre>
 */
public class GenericFrameParser implements FrameParser {

    private static final byte HEAD0 = (byte) 0xAA;
    private static final byte HEAD1 = (byte) 0x55;
    private static final byte TYPE_MEASURE = 0x01;

    @Override
    public DeviceData parse(byte[] buffer, int length) {
        if (buffer == null || length < 6) {
            return null;
        }
        // 找帧头
        int start = -1;
        for (int i = 0; i + 1 < length; i++) {
            if (buffer[i] == HEAD0 && buffer[i + 1] == HEAD1) {
                start = i;
                break;
            }
        }
        if (start < 0 || start + 5 >= length) {
            return null;
        }

        int len = buffer[start + 2] & 0xFF;
        if (start + 5 + len >= length) {
            return null;  // 帧还不完整，等下次读取
        }
        int type = buffer[start + 3] & 0xFF;

        int sum = len + type;
        for (int i = 0; i < len; i++) {
            sum += buffer[start + 4 + i] & 0xFF;
        }
        int cs = buffer[start + 4 + len] & 0xFF;
        if ((sum & 0xFF) != cs) {
            return null;  // 校验失败，丢弃
        }
        if (type != TYPE_MEASURE || len < 6) {
            return null;
        }

        int p = start + 4;
        int tempRaw = (buffer[p] & 0xFF) | ((buffer[p + 1] & 0xFF) << 8);
        DeviceData d = new DeviceData();
        d.temperature = tempRaw / 10.0;
        d.sbp = buffer[p + 2] & 0xFF;
        d.dbp = buffer[p + 3] & 0xFF;
        d.pulse = buffer[p + 4] & 0xFF;
        d.ts = System.currentTimeMillis();
        return d;
    }
}
