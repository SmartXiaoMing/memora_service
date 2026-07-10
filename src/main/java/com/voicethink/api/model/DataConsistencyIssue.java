package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据一致性问题
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DataConsistencyIssue {
    /**
     * 用户ID
     */
    private String userId;

    /**
     * 用户名
     */
    private String userName;

    /**
     * 用户邮箱
     */
    private String email;

    /**
     * 日期 (格式: YYYY-MM-DD)
     */
    private String date;

    /**
     * 录音时长（分钟）
     */
    private Integer sourceDurationMinutes = 0;

    /**
     * 源剧本事件数
     */
    private Integer sourceScenes = 0;

    /**
     * 源剧本时长（分钟）
     */
    private Double sourceScenesDurationMinutes = 0.0;

    /**
     * 每日回顾时长（分钟）
     */
    private Double reviewDurationMinutes = 0.0;

    /**
     * 每日回顾事件数
     */
    private Integer reviewEvents = 0;

    /**
     * 问题类型: NORMAL, MISSING_SCENES, MISSING_REVIEW, MISSING_BOTH
     */
    private String issueType = "NORMAL";

    /**
     * 回顾失败的原因
     */
    private String failureReason;

    /**
     * 关键洞察状态（如 "success"）
     */
    private String insightStatus;

    /**
     * 洞察失败的原因
     */
    private String insightReason;

    /**
     * 会议洞察任务状态
     */
    private String meetingInsightStatus;

    /**
     * 会议洞察失败的原因
     */
    private String meetingInsightReason;

    /**
     * 人物关系/抽取任务状态
     */
    private String personExtractionStatus;

    /**
     * 人物关系/抽取失败的原因
     */
    private String personExtractionReason;
}
