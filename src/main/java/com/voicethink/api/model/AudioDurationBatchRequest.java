package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 音频时长批量查询请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AudioDurationBatchRequest {
    /**
     * 用户ID列表
     */
    private List<String> user_ids;

    /**
     * 日期列表 (格式: YYYY-MM-DD)
     */
    private List<String> dates;
}
