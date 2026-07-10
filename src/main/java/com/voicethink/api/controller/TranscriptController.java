package com.voicethink.api.controller;

import com.voicethink.api.model.ApiResponse;
import com.voicethink.api.model.transcript.TranscriptJobSummary;
import com.voicethink.api.model.transcript.TranscriptResult;
import com.voicethink.api.service.transcript.TranscriptJobService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Controller
@ConditionalOnProperty(prefix = "app.transcript", name = "enabled", havingValue = "true", matchIfMissing = true)
@RequestMapping("/transcripts")
public class TranscriptController {

    @Autowired
    private TranscriptJobService transcriptJobService;

    @GetMapping
    public String index() {
        return "transcripts";
    }

    @GetMapping("/api/all")
    @ResponseBody
    public ResponseEntity<ApiResponse<List<TranscriptJobSummary>>> listAll() {
        try {
            return ResponseEntity.ok(ApiResponse.success("获取成功", transcriptJobService.listAllSummaries()));
        } catch (Exception e) {
            log.error("获取转写列表失败", e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }

    @GetMapping("/api/device/{deviceId}")
    @ResponseBody
    public ResponseEntity<ApiResponse<List<TranscriptJobSummary>>> listByDevice(@PathVariable String deviceId) {
        try {
            return ResponseEntity.ok(ApiResponse.success("获取成功", transcriptJobService.listByDevice(deviceId)));
        } catch (Exception e) {
            log.error("获取设备转写列表失败: {}", deviceId, e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }

    @GetMapping("/api/job/{jobId}")
    @ResponseBody
    public ResponseEntity<ApiResponse<TranscriptResult>> getJob(@PathVariable String jobId) {
        try {
            TranscriptResult result = transcriptJobService.getResult(jobId);
            if (result == null) {
                return ResponseEntity.ok(ApiResponse.error(404, "任务不存在"));
            }
            return ResponseEntity.ok(ApiResponse.success("获取成功", result));
        } catch (Exception e) {
            log.error("获取转写详情失败: {}", jobId, e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }

    @PostMapping("/api/job/{jobId}/retry")
    @ResponseBody
    public ResponseEntity<ApiResponse<TranscriptResult>> retryJob(@PathVariable String jobId) {
        try {
            TranscriptResult result = transcriptJobService.processJob(jobId);
            return ResponseEntity.ok(ApiResponse.success("重试完成", result));
        } catch (Exception e) {
            log.error("重试转写失败: {}", jobId, e);
            return ResponseEntity.ok(ApiResponse.error("重试失败: " + e.getMessage()));
        }
    }
}
