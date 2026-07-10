package com.voicethink.api.model;

import lombok.Data;

/**
 * 设备信息API响应模型
 */
@Data
public class DeviceInfoResponse {
    private String did;
    private String uid;
    private String user_tag;
    private String device_tag;
}

