package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 录音文件信息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AudioFileInfo {
    /**
     * 文件名
     */
    private String fileName;

    /**
     * 文件大小(字节)
     */
    private Long fileSize;

    /**
     * 文件大小(可读格式)
     */
    private String fileSizeReadable;

    /**
     * 上传时间
     */
    private LocalDateTime uploadTime;

    /**
     * 是否已归档
     */
    private Boolean archived;

    /**
     * 归档时间
     */
    private LocalDateTime archiveTime;

    /**
     * 录音时长(分钟)
     */
    private Integer recordingDurationMinutes;
}
