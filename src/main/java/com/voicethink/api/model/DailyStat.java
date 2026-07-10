package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单日统计数据
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DailyStat {
    /**
     * 日期 (YYYY-MM-DD格式)
     */
    private String date;

    /**
     * 当日上传总时长（分钟）
     */
    private Integer durationMinutes;

    /**
     * 当日上传总时长（可读格式）
     */
    private String durationReadable;

    /**
     * 当日上传文件数量
     */
    private Integer fileCount;
}
