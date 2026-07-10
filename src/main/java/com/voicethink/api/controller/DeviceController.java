package com.voicethink.api.controller;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.config.IntegrationConfig;
import com.voicethink.api.model.ApiResponse;
import com.voicethink.api.model.DeviceMessageRequest;
import com.voicethink.api.model.UserInfo;
import com.voicethink.api.service.AudioUploadService;
import com.voicethink.api.service.MessageService;
import com.voicethink.api.service.UserLogService;
import com.voicethink.api.utils.RestClient;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Slf4j
@RestController
@RequestMapping("/d")
public class DeviceController {

    @Autowired
    private AudioConfig audioConfig;

    @Autowired
    private AudioUploadService audioUploadService;

    @Autowired
    private UserLogService userLogService;

    @Autowired
    private MessageService messageService;

    @Autowired
    private IntegrationConfig integrationConfig;

    @PostMapping(value = "/upload_log", consumes = "multipart/form-data")
    public ResponseEntity<ApiResponse<Void>> uploadLog(
            @RequestParam("file") MultipartFile logFile,
            @RequestParam("device_id") String deviceId) {

        String trimmedDeviceId = StringUtils.trimToEmpty(deviceId);
        String mappedUserId = null;
        try {
            log.info("upload_log request, deviceId:{}, originalFilename:{}", trimmedDeviceId,
                    logFile != null ? logFile.getOriginalFilename() : null);

            if (logFile == null || logFile.isEmpty()) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "日志文件不能为空"));
            }

            if (StringUtils.isBlank(trimmedDeviceId)) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "device_id is required"));
            }

            mappedUserId = getUserIdByDeviceId(trimmedDeviceId);
            if (StringUtils.isBlank(mappedUserId)) {
                log.warn("upload_log without user mapping, deviceId:{}", trimmedDeviceId);
            }

            userLogService.appendLog(mappedUserId, logFile, trimmedDeviceId);
            log.info("upload_log success, userId:{}, deviceId:{}", mappedUserId, trimmedDeviceId);
            return ResponseEntity.ok(ApiResponse.success());
        } catch (IllegalArgumentException e) {
            log.warn("upload_log invalid arguments, userId:{}, deviceId:{}", mappedUserId, trimmedDeviceId, e);
            return ResponseEntity.badRequest().body(ApiResponse.error(400, e.getMessage()));
        } catch (Throwable e) {
            log.error("error to upload log file, userId:{}, deviceId:{}", mappedUserId, trimmedDeviceId, e);
            return ResponseEntity.internalServerError().body(ApiResponse.error(500, "internal error"));
        }
    }

    @PostMapping(value = "/upload_long_audio", consumes = "multipart/form-data")
    public ResponseEntity<ApiResponse<Void>> uploadLongAudio(
            @RequestParam("file") MultipartFile audioFile,
            @RequestParam("device_id") String deviceId) {

        try {
            log.info("upload_long_audio request, deviceId:{}, originalFilename:{}",
                    deviceId,
                    audioFile != null ? audioFile.getOriginalFilename() : null);

            if (StringUtils.isBlank(deviceId)) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "device_id is required"));
            }

            if (audioFile == null || audioFile.isEmpty()) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "音频文件不能为空"));
            }

            audioUploadService.saveAndScheduleTranscript(deviceId, audioFile);
            log.info("upload_long_audio saved locally and transcript scheduled, deviceId:{}", deviceId);
            return ResponseEntity.ok(ApiResponse.success());
        } catch (Throwable e) {
            log.error("error to upload_long_audio, deviceId:{}", deviceId, e);
            return ResponseEntity.internalServerError().body(ApiResponse.error(500, "internal error"));
        }
    }

    @PostMapping(value = "/upload_audio", consumes = "multipart/form-data")
    public ResponseEntity<ApiResponse<Void>> uploadAudio(
            @RequestParam("file") MultipartFile audioFile,
            @RequestParam("device_id") String deviceId) {

        try {
            log.info("upload_audio request received, deviceId:{}, originalFilename:{}, contentType:{}",
                    deviceId,
                    audioFile != null ? audioFile.getOriginalFilename() : null,
                    audioFile != null ? audioFile.getContentType() : null);
            // 验证请求参数
            if (deviceId == null || deviceId.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "Device ID is required"));
            }
            // 验证文件
            if (audioFile == null || audioFile.isEmpty()) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "Audio file is required"));
            }
            // 验证文件类型
            String contentType = audioFile.getContentType();
            String originalFilename = audioFile.getOriginalFilename();
            String filename = originalFilename != null ? originalFilename.toLowerCase() : "";
            
            // 支持的音频格式
            boolean isValidContentType = contentType != null && (
                    contentType.equals("audio/wav") ||
                    contentType.equals("audio/x-wav") ||
                    contentType.equals("audio/mp4") ||  // m4a
                    contentType.equals("audio/mpeg") || // mp3
                    contentType.equals("audio/mp3") ||
                    contentType.equals("audio/ogg") ||
                    contentType.equals("audio/vorbis")
            );
            
            // 通过文件扩展名验证（更可靠，因为某些客户端可能不发送正确的 content type）
            boolean isValidExtension = filename.endsWith(".wav") ||
                    filename.endsWith(".m4a") ||
                    filename.endsWith(".mp3") ||
                    filename.endsWith(".ogg");
            
            if (!isValidContentType && !isValidExtension) {
                return ResponseEntity.badRequest().body(
                        ApiResponse.error(400, "Only WAV, M4A, MP3, and OGG audio files are supported"));
            }
            audioUploadService.saveAndScheduleTranscript(deviceId, audioFile);
            return ResponseEntity.ok(ApiResponse.success());
        } catch (Throwable e) {
            log.error("error to upload audio file, deviceId:{}", deviceId, e);
            return ResponseEntity.internalServerError().body(ApiResponse.error(400, "internal error"));
        }
    }

    /**
     * 通过用户ID获取设备ID列表
     * 优先从配置文件中获取，如果配置文件中没有，则通过API获取
     * 
     * @param userId 用户ID
     * @return 设备ID列表，如果获取失败则返回空列表
     */
    private List<String> getDeviceIdsByUserId(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        List<String> deviceIds = audioConfig.getDeviceIdsByUid(userId);
        log.info("getDeviceIdsByUserId, userId:{}, matchedDeviceIds:{}", userId, deviceIds);
        return deviceIds;
    }

    /**
     * 通过设备ID获取用户ID
     * 优先从配置文件中获取，如果配置文件中没有，则通过API获取
     * 
     * @param deviceId 设备ID
     * @return 用户ID，如果获取失败则返回 null
     */
    private String getUserIdByDeviceId(String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return null;
        }
        
        UserInfo userInfo = audioConfig.getUserInfoByDid(deviceId);
        return userInfo != null ? userInfo.getUid() : null;
    }

    private List<Path> listNewAudioFilesForUser(String userId) throws Exception {
        List<String> deviceIds = getDeviceIdsByUserId(userId);
        List<Path> result = new ArrayList<>();
        log.info("listNewAudioFilesForUser start, userId:{}, deviceIds:{}", userId, deviceIds);
        for (String deviceId : deviceIds) {
            Path deviceDir = Paths.get(audioConfig.getBaseDir(), deviceId);
            if (!Files.exists(deviceDir) || !Files.isDirectory(deviceDir)) {
                log.info("device directory not found or not directory, deviceId:{}, dir:{}", deviceId,
                        deviceDir.toAbsolutePath());
                continue;
            }
            try (Stream<Path> stream = Files.list(deviceDir)) {
                List<Path> collected = stream.filter(p -> Files.isRegularFile(p)).collect(Collectors.toList());
                result.addAll(collected);
                log.info("scanned device directory, deviceId:{}, dir:{}, files:{}", deviceId,
                        deviceDir.toAbsolutePath(), collected.size());
            }
        }
        log.info("listNewAudioFilesForUser done, userId:{}, totalFiles:{}", userId, result.size());
        return result;
    }

    @GetMapping("/audio/has_new")
    public ResponseEntity<ApiResponse<Map<String, Object>>> hasNewAudio(@RequestParam("user_id") String userId) {
        try {
            log.info("hasNewAudio request, userId:{}", userId);
            if (userId == null || userId.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "user_id is required"));
            }
            List<Path> files = listNewAudioFilesForUser(userId);
            boolean hasNew = !files.isEmpty();
            Map<String, Object> data = new HashMap<>();
            data.put("hasNew", hasNew);
            data.put("count", files.size());
            log.info("hasNewAudio result, userId:{}, hasNew:{}, count:{}", userId, hasNew, files.size());
            return ResponseEntity.ok(ApiResponse.success(data));
        } catch (Throwable e) {
            log.error("error to check new audio, userId:{}", userId, e);
            return ResponseEntity.internalServerError().body(ApiResponse.error(500, "internal error"));
        }
    }

    @PostMapping("/audio/download_zip")
    public void downloadZipByUserId(@RequestParam("user_id") String userId, HttpServletResponse response) {
        try {
            long t0 = System.currentTimeMillis();
            log.info("downloadZipByUserId request, userId:{}", userId);
            if (userId == null || userId.trim().isEmpty()) {
                response.setStatus(400);
                response.getOutputStream().write("user_id is required".getBytes());
                response.getOutputStream().flush();
                return;
            }
            List<Path> files = listNewAudioFilesForUser(userId);
            if (files.isEmpty()) {
                log.info("downloadZipByUserId no files, userId:{}", userId);
                response.setStatus(204);
                return;
            }

            String filename = "audios_" + userId + "_" + System.currentTimeMillis() + ".zip";
            response.setStatus(200);
            response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
            response.setContentType("application/zip");

            log.info("downloadZipByUserId building zip, userId:{}, fileCount:{}, zipName:{}", userId, files.size(),
                    filename);
            try (OutputStream os = response.getOutputStream(); ZipOutputStream zos = new ZipOutputStream(os)) {
                for (Path p : files) {
                    String entryName = p.getFileName().toString();
                    zos.putNextEntry(new ZipEntry(entryName));
                    Files.copy(p, zos);
                    zos.closeEntry();
                }
                zos.finish();
                os.flush();
            }

            // 移动到归档目录
            int moveOk = 0;
            int moveFail = 0;
            for (Path p : files) {
                Path deviceDir = p.getParent();
                String deviceId = deviceDir.getFileName().toString();
                Path archiveDir = Paths.get(audioConfig.getArchiveDir(), deviceId);
                Files.createDirectories(archiveDir);
                Path target = archiveDir.resolve(p.getFileName());
                try {
                    Files.move(p, target, StandardCopyOption.REPLACE_EXISTING);
                    moveOk++;
                } catch (Throwable moveEx) {
                    moveFail++;
                    log.warn("failed to archive file: {} -> {}", p, target, moveEx);
                }
            }
            log.info("downloadZipByUserId done, userId:{}, archivedOk:{}, archivedFail:{}, costMs:{}",
                    userId, moveOk, moveFail, System.currentTimeMillis() - t0);
        } catch (Throwable e) {
            log.error("error to download zip by userId:{}", userId, e);
            try {
                response.setStatus(500);
                response.getOutputStream().write("internal error".getBytes());
                response.getOutputStream().flush();
            } catch (Exception ignore) {
            }
        }
    }

    @RequestMapping("/audio/upload")
    public void request(
            @RequestParam("filename") String filename,
            @RequestParam("did") String did,
            @RequestBody(required = false) byte[] body,
            HttpServletRequest request, HttpServletResponse response) throws Exception {
        log.info("request, did:{}, filename:{}", did, filename);
        String url = integrationConfig.getMeetingSummaryUploadUrl();
        if (url == null || url.isBlank()) {
            response.setStatus(503);
            response.getOutputStream().write("meeting summary upload url not configured".getBytes());
            response.getOutputStream().flush();
            return;
        }
        RestClient restClient = new RestClient();
        Map<String, String> header = new HashMap<>();
        Enumeration<String> it = request.getHeaderNames();
        while (it.hasMoreElements()) {
            String name = it.nextElement();
            if (StringUtils.equalsIgnoreCase(name, "Host")) {
                continue;
            }
            header.put(name, request.getHeader(name));
        }
        long t1 = System.currentTimeMillis();
        ResponseEntity<byte[]> responseEntity = restClient.forEntity(request.getMethod(), url, body, header);
        response.setStatus(responseEntity.getStatusCode().value());
        for (String key : responseEntity.getHeaders().keySet()) {
            response.setHeader(key, responseEntity.getHeaders().getFirst(key));
        }
        log.info("request cost:{}, url:{}, code:{}, content:{}",
                System.currentTimeMillis() - t1, url, responseEntity.getStatusCode(),
                new String(responseEntity.getBody()));
        response.getOutputStream().write(responseEntity.getBody());
        response.getOutputStream().flush();
    }

    @PostMapping("/send_message")
    public ResponseEntity<ApiResponse<Void>> sendMessage(@RequestBody DeviceMessageRequest request) {
        try {
            log.info("send_message request, deviceId:{}, content:{}", request.getDeviceId(), request.getContent());
            
            boolean success = messageService.processDeviceMessage(request.getDeviceId(), request.getContent());
            
            if (success) {
                log.info("send_message success, deviceId:{}", request.getDeviceId());
                return ResponseEntity.ok(ApiResponse.success());
            } else {
                log.warn("send_message failed, deviceId:{}", request.getDeviceId());
                return ResponseEntity.badRequest().body(ApiResponse.error(400, "消息发送失败"));
            }
            
        } catch (Exception e) {
            log.error("error to send message, deviceId:{}", request.getDeviceId(), e);
            return ResponseEntity.internalServerError().body(ApiResponse.error(500, "internal error"));
        }
    }
}
