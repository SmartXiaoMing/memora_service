package com.voicethink.api.controller;

import com.voicethink.api.model.ApiResponse;
import com.voicethink.api.model.AudioDurationResponse;
import com.voicethink.api.model.AudioDurationBatchRequest;
import com.voicethink.api.service.AudioDurationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 音频时长控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/audio-duration")
public class AudioDurationController {

    @Autowired
    private AudioDurationService audioDurationService;

    /**
     * 批量获取多个用户多个日期的音频时长数据
     * 
     * @param request 请求体，包含user_ids和dates列表
     * @return 音频时长响应列表
     */
    @PostMapping("/")
    public ResponseEntity<ApiResponse<List<AudioDurationResponse>>> getAudioDurationBatch(
            @RequestBody AudioDurationBatchRequest request) {
        try {
            log.info("收到批量音频时长查询请求: user_ids={}, dates={}", request.getUser_ids(), request.getDates());

            // 验证请求参数
            if (request.getUser_ids() == null || request.getUser_ids().isEmpty()) {
                return ResponseEntity.ok(ApiResponse.error("user_ids不能为空"));
            }

            if (request.getDates() == null || request.getDates().isEmpty()) {
                return ResponseEntity.ok(ApiResponse.error("dates不能为空"));
            }

            // 解析日期列表
            List<LocalDate> dates;
            try {
                dates = request.getDates().stream()
                        .map(dateStr -> LocalDate.parse(dateStr, DateTimeFormatter.ISO_LOCAL_DATE))
                        .collect(Collectors.toList());
            } catch (DateTimeParseException e) {
                return ResponseEntity.ok(ApiResponse.error("日期格式错误，应为YYYY-MM-DD格式"));
            }

            // 批量获取音频时长数据
            Map<String, AudioDurationResponse> batchResult = audioDurationService.getAudioDurationBatch(
                    request.getUser_ids(), dates);

            // 转换为列表格式返回
            List<AudioDurationResponse> responseList = batchResult.values().stream()
                    .collect(Collectors.toList());

            return ResponseEntity.ok(ApiResponse.success("获取成功", responseList));
        } catch (Exception e) {
            log.error("批量获取音频时长数据失败", e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }
}
