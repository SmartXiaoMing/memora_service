package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 音频时长查询请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AudioDurationRequest {
    /**
     * 用户ID
     */
    private String user_id;

    /**
     * 日期 (格式: YYYY-MM-DD)
     */
    private String date;
}

