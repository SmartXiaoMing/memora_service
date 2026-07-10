package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 用户录音状态
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserAudioStatus {
    /**
     * 设备ID
     */
    private String deviceId;

    /**
     * 用户ID (从device-user-map获取)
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
     * 录音总数
     */
    private Integer totalCount;

    /**
     * 已上传数量
     */
    private Integer uploadedCount;

    /**
     * 已归档数量
     */
    private Integer archivedCount;

    /**
     * 未归档数量
     */
    private Integer notArchivedCount;

    /**
     * 总文件大小
     */
    private Long totalSize;

    /**
     * 总文件大小(可读格式)
     */
    private String totalSizeReadable;

    /**
     * 总录音时长(分钟)
     */
    private Integer totalRecordingDurationMinutes;

    /**
     * 总录音时长(可读格式)
     */
    private String totalRecordingDurationReadable;

    /**
     * 录音文件列表
     */
    private List<AudioFileInfo> audioFiles;

    /**
     * 日志信息
     */
    private UserLogInfo logInfo;
}
