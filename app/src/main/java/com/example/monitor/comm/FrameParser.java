package com.example.monitor.comm;

/**
 * 设备协议解析器接口。
 *
 * <p>拿到实验箱真实协议文档后，新建一个实现类替换 {@link GenericFrameParser} 即可，
 * 上层蓝牙服务与业务代码完全不用改——这就是「数据源适配」的解耦点。
 */
public interface FrameParser {

    /**
     * 从接收缓冲区解析一帧数据。
     *
     * @param buffer 缓冲区
     * @param length 有效字节数
     * @return 解析成功返回数据，帧不完整或校验失败返回 null
     */
    DeviceData parse(byte[] buffer, int length);
}
