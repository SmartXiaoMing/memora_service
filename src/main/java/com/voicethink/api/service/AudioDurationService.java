package com.voicethink.api.service;

import com.voicethink.api.model.AudioDurationResponse;
import com.voicethink.api.utils.JsonUtils;
import com.voicethink.api.utils.RestClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 音频时长服务
 */
@Slf4j
@Service
public class AudioDurationService {

    @Autowired
    private AudioStatusService audioStatusService;

    @Autowired
    private RestClient restClient;

    // 外部API地址配置（如果未配置，使用默认值）
    @Value("${app.audio-duration.api-url:https://voicethink-app.prodx.xiaomi.com/api/audio-duration/}")
    private String audioDurationApiUrl;

    /**
     * 获取指定用户指定日期的完整音频时长数据
     * 
     * @param userId 用户ID
     * @param date   日期
     * @return 音频时长响应
     */
    public AudioDurationResponse getAudioDuration(String userId, LocalDate date) {
        log.info("获取用户 {} 在日期 {} 的音频时长数据", userId, date);

        AudioDurationResponse response = new AudioDurationResponse();
        response.setUser_id(userId);
        response.setDate(date.format(DateTimeFormatter.ISO_LOCAL_DATE));

        // 1. 获取录音时长（从文件系统）- 用于日志记录
        Integer recordingDuration = audioStatusService.getUserDailyRecordingDuration(userId, date);

        // 2. 从外部API获取源剧本和每日回顾数据（使用批量接口）
        try {
            List<String> userIds = Collections.singletonList(userId);
            List<LocalDate> dates = Collections.singletonList(date);
            Map<String, AudioDurationResponse> batchResult = getAudioDurationBatch(userIds, dates);

            String key = userId + "_" + date.format(DateTimeFormatter.ISO_LOCAL_DATE);
            AudioDurationResponse apiResponse = batchResult.get(key);

            if (apiResponse != null) {
                response.setSource_scenes(apiResponse.getSource_scenes());
                response.setSource_duration_minutes(apiResponse.getSource_duration_minutes());
                response.setDaily_review_events(apiResponse.getDaily_review_events());
                response.setDaily_review_duration_minutes(apiResponse.getDaily_review_duration_minutes());
            }
        } catch (Exception e) {
            log.warn("获取音频时长数据失败: userId={}, date={}, error={}", userId, date, e.getMessage());
            // 使用默认值0
        }

        log.info("用户 {} 在日期 {} 的音频时长数据: 录音={}分钟, 源剧本时长={}分钟, 源剧本事件={}, 回顾时长={}分钟, 回顾事件={}",
                userId, date, recordingDuration, response.getSource_duration_minutes(),
                response.getSource_scenes(), response.getDaily_review_duration_minutes(),
                response.getDaily_review_events());

        return response;
    }

    /**
     * 批量获取多个用户多个日期的音频时长数据
     * 
     * @param userIds 用户ID列表
     * @param dates   日期列表
     * @return 音频时长响应列表，key为"userId_date"格式，value为AudioDurationResponse
     */
    public Map<String, AudioDurationResponse> getAudioDurationBatch(List<String> userIds, List<LocalDate> dates) {
        log.info("批量获取音频时长数据: userIds={}, dates={}", userIds, dates);

        if (userIds == null || userIds.isEmpty() || dates == null || dates.isEmpty()) {
            log.warn("批量查询参数为空，返回空结果");
            return new HashMap<>();
        }

        // 从外部API批量获取数据
        Map<String, AudioDurationResponse> resultMap = new HashMap<>();

        try {
            List<Map<String, Object>> batchData = getAudioDurationBatchFromApi(userIds, dates);
            log.info("批量API调用成功，返回 {} 条数据", batchData != null ? batchData.size() : 0);

            if (batchData != null && !batchData.isEmpty()) {
                // 解析批量响应数据
                int parsedCount = 0;
                for (Map<String, Object> item : batchData) {
                    AudioDurationResponse response = parseApiResponse(item);
                    if (response != null && response.getUser_id() != null && response.getDate() != null) {
                        String key = response.getUser_id() + "_" + response.getDate();
                        resultMap.put(key, response);
                        parsedCount++;
                        log.debug("解析数据: userId={}, date={}, 源剧本时长={}, 回顾时长={}",
                                response.getUser_id(), response.getDate(),
                                response.getSource_duration_minutes(),
                                response.getDaily_review_duration_minutes());
                    } else {
                        log.warn("解析数据失败，response为null或缺少必要字段: {}", item);
                    }
                }
                log.info("成功解析 {} 条数据", parsedCount);
            } else {
                log.warn("批量API返回数据为空或null");
            }
        } catch (Exception e) {
            log.error("批量获取音频时长数据失败: userIds={}, dates={}, error={}", userIds, dates, e.getMessage(), e);
            // 即使批量查询失败，也返回空结果，不抛出异常
        }

        // 对于没有从API获取到数据的用户和日期，创建默认响应（使用录音时长）
        for (String userId : userIds) {
            for (LocalDate date : dates) {
                String key = userId + "_" + date.format(DateTimeFormatter.ISO_LOCAL_DATE);
                if (!resultMap.containsKey(key)) {
                    // 创建默认响应（录音时长会在MonitoringService中从DailyStat获取）
                    AudioDurationResponse response = new AudioDurationResponse();
                    response.setUser_id(userId);
                    response.setDate(date.format(DateTimeFormatter.ISO_LOCAL_DATE));
                    response.setSource_duration_minutes(0.0);
                    response.setSource_scenes(0);
                    response.setDaily_review_duration_minutes(0.0);
                    response.setDaily_review_events(0);

                    resultMap.put(key, response);
                }
            }
        }

        log.info("批量获取音频时长数据完成: 返回 {} 条记录", resultMap.size());
        return resultMap;
    }

    /**
     * 从外部API批量获取音频时长数据
     * 
     * @param userIds 用户ID列表
     * @param dates   日期列表
     * @return 音频时长数据列表（List<Map>格式）
     */
    private List<Map<String, Object>> getAudioDurationBatchFromApi(List<String> userIds, List<LocalDate> dates) {
        // 如果未配置外部API地址，返回null（使用默认值）
        if (audioDurationApiUrl == null || audioDurationApiUrl.isEmpty()) {
            log.debug("音频时长API地址未配置，跳过外部API调用");
            return null;
        }

        try {
            // 构建批量请求体
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("user_ids", userIds);
            List<String> dateStrings = dates.stream()
                    .map(date -> date.format(DateTimeFormatter.ISO_LOCAL_DATE))
                    .collect(Collectors.toList());
            requestBody.put("dates", dateStrings);

            String requestJson = JsonUtils.toJsonString(requestBody);
            log.info("批量调用音频时长API: url={}, request={}", audioDurationApiUrl, requestJson);

            // 调用外部API
            String responseJson = restClient.post(audioDurationApiUrl, requestJson);
            log.info("音频时长API批量响应: {}", responseJson);

            if (responseJson == null || responseJson.trim().isEmpty()) {
                log.warn("API响应为空");
                return null;
            }

            // 解析响应 - 接口返回格式为 {"results": [...]}
            Map<String, Object> responseMap = JsonUtils.toMap(responseJson);

            // 从results字段中获取数据列表
            if (!responseMap.containsKey("results")) {
                log.error("API响应中缺少results字段: {}", responseJson);
                throw new RuntimeException("API响应格式错误：缺少results字段");
            }

            Object resultsObj = responseMap.get("results");
            if (!(resultsObj instanceof List)) {
                log.error("API响应中results字段不是数组类型: {}", resultsObj);
                throw new RuntimeException("API响应格式错误：results字段不是数组类型");
            }

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> resultsList = (List<Map<String, Object>>) resultsObj;
            log.info("从results字段中解析到 {} 条数据", resultsList.size());
            return resultsList;
        } catch (Exception e) {
            log.error("批量调用音频时长API失败: url={}, userIds={}, dates={}", audioDurationApiUrl, userIds, dates, e);
            throw e;
        }
    }

    /**
     * 解析API响应数据为AudioDurationResponse对象
     * 
     * @param apiData API返回的数据（Map格式）
     * @return AudioDurationResponse对象
     */
    private AudioDurationResponse parseApiResponse(Map<String, Object> apiData) {
        if (apiData == null) {
            return null;
        }

        AudioDurationResponse response = new AudioDurationResponse();

        // 获取用户ID
        Object userIdObj = apiData.get("user_id");
        if (userIdObj != null) {
            response.setUser_id(userIdObj.toString());
        }

        // 获取日期
        Object dateObj = apiData.get("date");
        if (dateObj != null) {
            response.setDate(dateObj.toString());
        }

        // 获取源剧本事件数
        Object scenesObj = apiData.get("source_scenes");
        if (scenesObj != null && scenesObj instanceof Number) {
            response.setSource_scenes(((Number) scenesObj).intValue());
        }

        // 获取源剧本时长（处理空值情况：null、空字符串、"null"字符串等）
        Object scenesDurationObj = apiData.get("source_duration_minutes");
        if (scenesDurationObj == null) {
            response.setSource_duration_minutes(0.0);
        } else if (scenesDurationObj instanceof Number) {
            response.setSource_duration_minutes(((Number) scenesDurationObj).doubleValue());
        } else if (scenesDurationObj instanceof String) {
            String durationStr = ((String) scenesDurationObj).trim();
            if (durationStr.isEmpty() || durationStr.equalsIgnoreCase("null")) {
                response.setSource_duration_minutes(0.0);
            } else {
                try {
                    response.setSource_duration_minutes(Double.parseDouble(durationStr));
                } catch (NumberFormatException e) {
                    log.warn("源剧本时长格式错误: {}", durationStr);
                    response.setSource_duration_minutes(0.0);
                }
            }
        } else {
            // 其他类型，默认设为0
            response.setSource_duration_minutes(0.0);
        }

        // 获取每日回顾事件数
        Object reviewEventsObj = apiData.get("daily_review_events");
        if (reviewEventsObj != null && reviewEventsObj instanceof Number) {
            response.setDaily_review_events(((Number) reviewEventsObj).intValue());
        }

        // 获取每日回顾时长（处理空值情况：null、空字符串、"null"字符串等）
        Object reviewDurationObj = apiData.get("daily_review_duration_minutes");
        if (reviewDurationObj == null) {
            response.setDaily_review_duration_minutes(0.0);
        } else if (reviewDurationObj instanceof Number) {
            response.setDaily_review_duration_minutes(((Number) reviewDurationObj).doubleValue());
        } else if (reviewDurationObj instanceof String) {
            String durationStr = ((String) reviewDurationObj).trim();
            if (durationStr.isEmpty() || durationStr.equalsIgnoreCase("null")) {
                response.setDaily_review_duration_minutes(0.0);
            } else {
                try {
                    response.setDaily_review_duration_minutes(Double.parseDouble(durationStr));
                } catch (NumberFormatException e) {
                    log.warn("每日回顾时长格式错误: {}", durationStr);
                    response.setDaily_review_duration_minutes(0.0);
                }
            }
        } else {
            // 其他类型，默认设为0
            response.setDaily_review_duration_minutes(0.0);
        }

        // 获取回顾失败的原因（即使为 null 也设置，确保字段存在）
        Object failureReasonObj = apiData.get("failure_reason");
        if (failureReasonObj != null) {
            String reasonStr = failureReasonObj.toString().trim();
            // 处理字符串 "null" 的情况
            response.setFailure_reason(
                    reasonStr.isEmpty() || reasonStr.equalsIgnoreCase("null") ? "" : reasonStr);
        } else {
            // 如果外部 API 没有返回该字段，设置为空字符串，确保字段存在
            response.setFailure_reason("");
        }

        // 获取关键洞察状态
        Object insightStatusObj = apiData.get("insight_status");
        if (insightStatusObj != null) {
            response.setInsight_status(insightStatusObj.toString());
        }

        // 获取洞察失败的原因（即使为 null 也设置，确保字段存在）
        Object insightReasonObj = apiData.get("insight_reason");
        if (insightReasonObj != null) {
            String reasonStr = insightReasonObj.toString().trim();
            // 处理字符串 "null" 的情况
            response.setInsight_reason(
                    reasonStr.isEmpty() || reasonStr.equalsIgnoreCase("null") ? "" : reasonStr);
        } else {
            // 如果外部 API 没有返回该字段，设置为空字符串，确保字段存在
            response.setInsight_reason("");
        }

        // 获取会议洞察任务状态
        Object meetingInsightStatusObj = apiData.get("meeting_insight_status");
        if (meetingInsightStatusObj != null) {
            response.setMeeting_insight_status(meetingInsightStatusObj.toString());
        }

        // 获取会议洞察失败的原因（即使为 null 也设置，确保字段存在）
        Object meetingInsightReasonObj = apiData.get("meeting_insight_reason");
        if (meetingInsightReasonObj != null) {
            String reasonStr = meetingInsightReasonObj.toString().trim();
            response.setMeeting_insight_reason(
                    reasonStr.isEmpty() || reasonStr.equalsIgnoreCase("null") ? "" : reasonStr);
        } else {
            response.setMeeting_insight_reason("");
        }

        // 获取人物抽取任务状态
        Object personExtractionStatusObj = apiData.get("person_extraction_status");
        if (personExtractionStatusObj != null) {
            response.setPerson_extraction_status(personExtractionStatusObj.toString());
        }

        // 获取人物抽取失败的原因（即使为 null 也设置，确保字段存在）
        Object personExtractionReasonObj = apiData.get("person_extraction_reason");
        if (personExtractionReasonObj != null) {
            String reasonStr = personExtractionReasonObj.toString().trim();
            response.setPerson_extraction_reason(
                    reasonStr.isEmpty() || reasonStr.equalsIgnoreCase("null") ? "" : reasonStr);
        } else {
            response.setPerson_extraction_reason("");
        }

        return response;
    }

    /**
     * 从外部API获取音频时长数据（包含源剧本和每日回顾）- 单个查询（保留用于兼容）
     * 
     * @param userId 用户ID
     * @param date   日期
     * @return 音频时长数据（Map格式）
     */
    private Map<String, Object> getAudioDurationFromApi(String userId, LocalDate date) {
        // 如果未配置外部API地址，返回null（使用默认值）
        if (audioDurationApiUrl == null || audioDurationApiUrl.isEmpty()) {
            log.debug("音频时长API地址未配置，跳过外部API调用");
            return null;
        }

        try {
            // 构建请求体
            Map<String, String> requestBody = new HashMap<>();
            requestBody.put("user_id", userId);
            requestBody.put("date", date.format(DateTimeFormatter.ISO_LOCAL_DATE));

            String requestJson = JsonUtils.toJsonString(requestBody);
            log.debug("调用音频时长API: url={}, request={}", audioDurationApiUrl, requestJson);

            // 调用外部API
            String responseJson = restClient.post(audioDurationApiUrl, requestJson);
            log.debug("音频时长API响应: {}", responseJson);

            // 解析响应
            Map<String, Object> responseMap = JsonUtils.toMap(responseJson);
            return responseMap;
        } catch (Exception e) {
            log.error("调用音频时长API失败: url={}, userId={}, date={}", audioDurationApiUrl, userId, date, e);
            throw e;
        }
    }
}
