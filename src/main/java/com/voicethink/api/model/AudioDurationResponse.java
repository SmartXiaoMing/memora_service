package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 音频时长查询响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AudioDurationResponse {
    /**
     * 用户ID
     */
    private String user_id;

    /**
     * 日期 (格式: YYYY-MM-DD)
     */
    private String date;

    /**
     * 源剧本时长（分钟）
     */
    private Double source_duration_minutes = 0.0;

    /**
     * 源剧本事件数
     */
    private Integer source_scenes = 0;

    /**
     * 每日回顾时长（分钟）
     */
    private Double daily_review_duration_minutes = 0.0;

    /**
     * 每日回顾事件数
     */
    private Integer daily_review_events = 0;

    /**
     * 回顾失败的原因（每日回顾任务）
     */
    private String failure_reason;

    /**
     * 关键洞察状态（如 "success"）
     */
    private String insight_status;

    /**
     * 洞察失败的原因（关键洞察任务）
     */
    private String insight_reason;

    /**
     * 会议洞察任务状态
     */
    private String meeting_insight_status;

    /**
     * 会议洞察任务失败原因
     */
    private String meeting_insight_reason;

    /**
     * 人物抽取任务状态
     */
    private String person_extraction_status;

    /**
     * 人物抽取任务失败原因
     */
    private String person_extraction_reason;
}
