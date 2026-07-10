package com.voicethink.api.controller;

import com.voicethink.api.model.ApiResponse;
import com.voicethink.api.model.DailyUploadStats;
import com.voicethink.api.model.AudioStatusAllResponse;
import com.voicethink.api.model.UserAudioStatus;
import com.voicethink.api.model.UserLogInfo;
import com.voicethink.api.model.DataConsistencyIssue;
import com.voicethink.api.service.AudioStatusService;
import com.voicethink.api.service.UserLogService;
import com.voicethink.api.service.MonitoringService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 录音状态控制器
 */
@Slf4j
@Controller
@ConditionalOnProperty(prefix = "app.features", name = "audio-status-enabled", havingValue = "true", matchIfMissing = true)
@RequestMapping("/audio-status")
public class AudioStatusController {

    @Autowired
    private AudioStatusService audioStatusService;

    @Autowired
    private UserLogService userLogService;

    @Autowired
    private MonitoringService monitoringService;

    /**
     * 显示录音状态页面
     */
    @GetMapping
    public String index() {
        return "audio-status";
    }

    /**
     * 获取所有用户的录音状态
     */
    @GetMapping("/api/all")
    @ResponseBody
    public ResponseEntity<ApiResponse<AudioStatusAllResponse>> getAllUsersStatus() {
        long controllerStartTime = System.currentTimeMillis();
        try {
            log.info("获取所有用户录音状态与上周统计");

            long futureStartTime = System.currentTimeMillis();
            CompletableFuture<List<UserAudioStatus>> usersFuture = CompletableFuture.supplyAsync(
                    () -> {
                        long start = System.currentTimeMillis();
                        List<UserAudioStatus> result = audioStatusService.getAllUsersAudioStatus();
                        log.info("getAllUsersAudioStatus 完成，耗时: {}ms", System.currentTimeMillis() - start);
                        return result;
                    });
            CompletableFuture<List<DailyUploadStats>> statsFuture = CompletableFuture.supplyAsync(
                    () -> {
                        long start = System.currentTimeMillis();
                        List<DailyUploadStats> result = audioStatusService.getLastWeekDailyStatsCached();
                        log.info("getLastWeekDailyStatsCached 完成，耗时: {}ms", System.currentTimeMillis() - start);
                        return result;
                    });
            long futureEndTime = System.currentTimeMillis();
            log.info("创建并行任务耗时: {}ms", (futureEndTime - futureStartTime));

            long joinStartTime = System.currentTimeMillis();
            List<UserAudioStatus> statusList = usersFuture.join();
            long usersJoinTime = System.currentTimeMillis();
            log.info("等待 usersFuture.join() 完成，耗时: {}ms", (usersJoinTime - joinStartTime));

            List<DailyUploadStats> statsList = statsFuture.join();
            long statsJoinTime = System.currentTimeMillis();
            log.info("等待 statsFuture.join() 完成，耗时: {}ms", (statsJoinTime - usersJoinTime));

            long buildStartTime = System.currentTimeMillis();
            AudioStatusAllResponse data = new AudioStatusAllResponse();
            data.setUsers(statusList);
            data.setWeeklyStats(statsList);
            long buildEndTime = System.currentTimeMillis();
            log.info("构建响应对象耗时: {}ms", (buildEndTime - buildStartTime));

            long totalTime = System.currentTimeMillis() - controllerStartTime;
            log.info("getAllUsersStatus 接口总耗时: {}ms", totalTime);

            return ResponseEntity.ok(ApiResponse.success("获取成功", data));
        } catch (Exception e) {
            long totalTime = System.currentTimeMillis() - controllerStartTime;
            log.error("获取录音状态/统计失败，已耗时: {}ms", totalTime, e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }

    /**
     * 获取指定设备的录音状态
     */
    @GetMapping("/api/device/{deviceId}")
    @ResponseBody
    public ResponseEntity<ApiResponse<UserAudioStatus>> getDeviceStatus(@PathVariable String deviceId) {
        try {
            log.info("获取设备 {} 的录音状态", deviceId);
            UserAudioStatus status = audioStatusService.getDeviceAudioStatus(deviceId);
            return ResponseEntity.ok(ApiResponse.success("获取成功", status));
        } catch (Exception e) {
            log.error("获取设备录音状态失败: {}", deviceId, e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }

    /**
     * 获取用户日志内容
     */
    @GetMapping("/api/log/device/{deviceId}")
    @ResponseBody
    public ResponseEntity<ApiResponse<UserLogInfo>> getDeviceLog(@PathVariable String deviceId,
            @RequestParam(value = "lines", required = false) Integer lines) {
        try {
            log.info("获取设备日志, deviceId:{}, lines:{}", deviceId, lines);
            UserLogInfo logInfo = userLogService.getDetailByDevice(deviceId, lines);
            return ResponseEntity.ok(ApiResponse.success("获取成功", logInfo));
        } catch (Exception e) {
            log.error("获取设备日志失败: {}", deviceId, e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }

    /**
     * 下载设备日志文件
     */
    @GetMapping("/api/log/device/{deviceId}/download")
    public ResponseEntity<Resource> downloadDeviceLog(@PathVariable String deviceId) {
        try {
            log.info("下载设备日志, deviceId:{}", deviceId);
            Resource resource = userLogService.getLogFileResource(deviceId);

            if (resource == null || !resource.exists()) {
                log.warn("日志文件不存在, deviceId:{}", deviceId);
                return ResponseEntity.notFound().build();
            }

            // 生成下载文件名
            String sanitizedDeviceId = deviceId.replaceAll("[^a-zA-Z0-9._-]", "_");
            String timestamp = java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String filename = sanitizedDeviceId + "_combined_" + timestamp + ".log";

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .body(resource);
        } catch (Exception e) {
            log.error("下载设备日志失败: {}", deviceId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    // 原 /api/stats/weekly 统计接口已合并到 /api/all 的返回结构中

    /**
     * 获取数据一致性问题列表
     * 
     * @param startDate 开始日期 (格式: YYYY-MM-DD)
     * @param endDate   结束日期 (格式: YYYY-MM-DD)
     * @return 数据一致性问题列表
     */
    @GetMapping("/api/monitoring/issues")
    @ResponseBody
    public ResponseEntity<ApiResponse<java.util.List<DataConsistencyIssue>>> getMonitoringIssues(
            @RequestParam(value = "startDate", required = false) String startDate,
            @RequestParam(value = "endDate", required = false) String endDate) {
        try {
            java.time.LocalDate start;
            java.time.LocalDate end;

            // 如果没有提供日期，默认使用昨天
            if (startDate == null || startDate.isEmpty()) {
                end = java.time.LocalDate.now().minusDays(1); // 昨天
                start = end; // 默认只查询昨天
            } else {
                start = java.time.LocalDate.parse(startDate, java.time.format.DateTimeFormatter.ISO_LOCAL_DATE);
                if (endDate == null || endDate.isEmpty()) {
                    end = start; // 如果只提供了开始日期，结束日期默认为同一天
                } else {
                    end = java.time.LocalDate.parse(endDate, java.time.format.DateTimeFormatter.ISO_LOCAL_DATE);
                }
            }

            log.info("获取数据一致性问题列表: startDate={}, endDate={}", start, end);
            java.util.List<DataConsistencyIssue> issues = monitoringService.getDataConsistencyIssues(start, end);
            return ResponseEntity.ok(ApiResponse.success("获取成功", issues));
        } catch (Exception e) {
            log.error("获取数据一致性问题列表失败", e);
            return ResponseEntity.ok(ApiResponse.error("获取失败: " + e.getMessage()));
        }
    }
}
