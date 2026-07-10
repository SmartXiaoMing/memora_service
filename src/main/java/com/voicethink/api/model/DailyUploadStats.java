package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 每日上传统计（包含用户信息）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DailyUploadStats {
    /**
     * 用户ID
     */
    private String userId;

    /**
     * 用户名称
     */
    private String userName;

    /**
     * 用户邮箱
     */
    private String email;

    /**
     * 设备ID
     */
    private String deviceId;

    /**
     * 每日统计数据列表
     */
    private List<DailyStat> dailyStats;
}
