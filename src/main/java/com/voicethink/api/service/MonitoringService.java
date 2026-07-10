package com.voicethink.api.service;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.model.AudioDurationResponse;
import com.voicethink.api.model.DataConsistencyIssue;
import com.voicethink.api.model.DailyStat;
import com.voicethink.api.model.DailyUploadStats;
import com.voicethink.api.model.UserInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 监控服务 - 检测数据一致性问题
 */
@Slf4j
@Service
public class MonitoringService {

    @Autowired
    private AudioStatusService audioStatusService;

    @Autowired
    private AudioDurationService audioDurationService;

    @Autowired
    private AudioConfig audioConfig;

    /**
     * 获取指定日期范围内的数据一致性问题列表
     * 
     * @param startDate 开始日期
     * @param endDate   结束日期
     * @return 数据一致性问题列表
     */
    public List<DataConsistencyIssue> getDataConsistencyIssues(LocalDate startDate, LocalDate endDate) {
        log.info("开始检测数据一致性问题: startDate={}, endDate={}", startDate, endDate);

        List<DataConsistencyIssue> issues = new ArrayList<>();

        // 获取所有用户有录音的日期（复用getLastWeekDailyStats的逻辑，但需要按日期范围筛选）
        List<DailyUploadStats> weeklyStats = audioStatusService.getLastWeekDailyStats();
        Map<String, UserInfo> deviceUserMap = audioConfig.getDeviceUserMap();

        log.info("获取到 {} 个用户的统计数据", weeklyStats.size());

        // 第一步：收集所有需要查询的用户和日期，以及对应的DailyStat信息
        List<String> userIdsToQuery = new ArrayList<>();
        List<LocalDate> datesToQuery = new ArrayList<>();
        Map<String, UserInfo> userIdToUserInfoMap = new HashMap<>();
        // key: "userId_date", value: DailyStat
        Map<String, DailyStat> dailyStatMap = new HashMap<>();

        for (DailyUploadStats userStats : weeklyStats) {
            String userId = userStats.getUserId();
            UserInfo userInfo = null;

            // 从deviceUserMap中找到用户信息
            for (Map.Entry<String, UserInfo> entry : deviceUserMap.entrySet()) {
                if (entry.getValue().getUid().equals(userId)) {
                    userInfo = entry.getValue();
                    break;
                }
            }
            userIdToUserInfoMap.put(userId, userInfo);

            // 遍历该用户的每日统计
            if (userStats.getDailyStats() != null) {
                for (DailyStat dailyStat : userStats.getDailyStats()) {
                    String dateStr = dailyStat.getDate();
                    LocalDate date = LocalDate.parse(dateStr, DateTimeFormatter.ISO_LOCAL_DATE);

                    // 只处理指定日期范围内的数据
                    if (date.isBefore(startDate) || date.isAfter(endDate)) {
                        continue;
                    }

                    // 只处理有录音时长的用户（时长>0），因为只有有录音才需要检查剧本和回顾
                    if (dailyStat.getDurationMinutes() > 0) {
                        if (!userIdsToQuery.contains(userId)) {
                            userIdsToQuery.add(userId);
                        }
                        if (!datesToQuery.contains(date)) {
                            datesToQuery.add(date);
                        }
                        String key = userId + "_" + dateStr;
                        dailyStatMap.put(key, dailyStat);
                    }
                }
            }
        }

        log.info("需要批量查询: {} 个用户, {} 个日期, 共 {} 条记录",
                userIdsToQuery.size(), datesToQuery.size(), dailyStatMap.size());

        // 第二步：批量查询音频时长数据
        Map<String, AudioDurationResponse> batchAudioDurationMap = new HashMap<>();
        if (!userIdsToQuery.isEmpty() && !datesToQuery.isEmpty()) {
            try {
                batchAudioDurationMap = audioDurationService.getAudioDurationBatch(userIdsToQuery, datesToQuery);
                log.info("批量查询完成，获取到 {} 条数据", batchAudioDurationMap.size());
            } catch (Exception e) {
                log.error("批量查询音频时长数据失败", e);
            }
        }

        // 第三步：构建问题列表
        for (Map.Entry<String, DailyStat> entry : dailyStatMap.entrySet()) {
            String key = entry.getKey();
            DailyStat dailyStat = entry.getValue();

            String[] parts = key.split("_", 2);
            if (parts.length != 2) {
                continue;
            }
            String userId = parts[0];
            String dateStr = parts[1];

            UserInfo userInfo = userIdToUserInfoMap.get(userId);
            AudioDurationResponse audioDuration = batchAudioDurationMap.get(key);

            if (audioDuration == null) {
                // 如果批量查询没有返回数据，创建默认响应
                audioDuration = new AudioDurationResponse();
                audioDuration.setUser_id(userId);
                audioDuration.setDate(dateStr);
                audioDuration.setSource_duration_minutes(0.0);
                audioDuration.setSource_scenes(0);
                audioDuration.setDaily_review_duration_minutes(0.0);
                audioDuration.setDaily_review_events(0);
            }

            // 判断是否有问题
            boolean hasRecording = dailyStat.getDurationMinutes() > 0;
            boolean hasScenes = audioDuration.getSource_scenes() != null && audioDuration.getSource_scenes() > 0;
            boolean hasReview = audioDuration.getDaily_review_events() != null
                    && audioDuration.getDaily_review_events() > 0;
            // 判断关键洞察状态
            boolean hasInsightSuccess = audioDuration.getInsight_status() != null
                    && "success".equals(audioDuration.getInsight_status());

            String issueType = "NORMAL";
            if (hasRecording && !hasScenes && !hasReview) {
                issueType = "MISSING_BOTH";
            } else if (hasRecording && !hasScenes) {
                issueType = "MISSING_SCENES";
            } else if (hasRecording && !hasReview) {
                issueType = "MISSING_REVIEW";
            } else if (hasRecording && hasScenes && hasReview && !hasInsightSuccess) {
                // 如果有录音、有剧本、有回顾，但关键洞察失败，标记为关键洞察失败
                issueType = "INSIGHT_FAILED";
            }

            // 创建问题记录
            DataConsistencyIssue issue = new DataConsistencyIssue();
            issue.setUserId(userId);
            issue.setUserName(userInfo != null ? userInfo.getUserName() : userId);
            issue.setEmail(userInfo != null ? userInfo.getEmail() : "");
            issue.setDate(dateStr);
            issue.setSourceDurationMinutes(dailyStat.getDurationMinutes());
            issue.setSourceScenes(audioDuration.getSource_scenes());
            issue.setSourceScenesDurationMinutes(audioDuration.getSource_duration_minutes());
            issue.setReviewDurationMinutes(audioDuration.getDaily_review_duration_minutes());
            issue.setReviewEvents(audioDuration.getDaily_review_events());
            issue.setIssueType(issueType);
            issue.setFailureReason(audioDuration.getFailure_reason());
            issue.setInsightStatus(audioDuration.getInsight_status());
            issue.setInsightReason(audioDuration.getInsight_reason());
            // 新增：会议洞察 & 人物抽取任务的状态和错误原因
            issue.setMeetingInsightStatus(audioDuration.getMeeting_insight_status());
            issue.setMeetingInsightReason(audioDuration.getMeeting_insight_reason());
            issue.setPersonExtractionStatus(audioDuration.getPerson_extraction_status());
            issue.setPersonExtractionReason(audioDuration.getPerson_extraction_reason());

            issues.add(issue);
        }

        log.info("数据一致性检测完成: 共检测 {} 条记录", issues.size());
        return issues;
    }
}
