package com.voicethink.api.service;

import com.voicethink.api.config.LogConfig;
import com.voicethink.api.model.UserLogInfo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 用户日志服务
 */
@Slf4j
@Service
public class UserLogService {

    private static final int COPY_BUFFER_SIZE = 8192;

    @Autowired
    private LogConfig logConfig;

    /**
     * 追加日志
     */
    public void appendLog(String userId, MultipartFile logFile, String deviceId) throws IOException {
        if (logFile == null || logFile.isEmpty()) {
            throw new IllegalArgumentException("日志文件不能为空");
        }

        String resolvedDeviceId = sanitizeDeviceId(deviceId);
        if (StringUtils.isBlank(resolvedDeviceId)) {
            throw new IllegalArgumentException("无法确定设备ID");
        }

        Path deviceDir = Paths.get(logConfig.getBaseDir(), resolvedDeviceId);
        Files.createDirectories(deviceDir);

        String originalFilename = safeFileName(logFile.getOriginalFilename());
        String timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS").format(LocalDateTime.now());
        Path originalTarget = deviceDir.resolve(timestamp + "_" + originalFilename);

        if (logConfig.isKeepOriginalFile()) {
            try (InputStream in = logFile.getInputStream()) {
                Files.copy(in, originalTarget, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        if (logConfig.isMergeEnabled()) {
            Path mergedFile = deviceDir.resolve(logConfig.getMergedFileName());
            String header = buildHeader(userId,
                    StringUtils.isBlank(deviceId) ? resolvedDeviceId : deviceId,
                    originalFilename);
            try (OutputStream out = Files.newOutputStream(mergedFile,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                out.write(header.getBytes(StandardCharsets.UTF_8));
                try (InputStream in = logFile.getInputStream()) {
                    byte[] buffer = new byte[COPY_BUFFER_SIZE];
                    int len;
                    while ((len = in.read(buffer)) != -1) {
                        out.write(buffer, 0, len);
                    }
                }
                out.write(System.lineSeparator().getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * 获取预览信息
     */
    public UserLogInfo getPreviewByDevice(String deviceId) {
        return buildLogInfo(deviceId, logConfig.getPreviewLines());
    }

    /**
     * 获取详情信息
     */
    public UserLogInfo getDetailByDevice(String deviceId, Integer expectLines) {
        int limit = logConfig.getDetailLines();
        if (expectLines != null && expectLines > 0) {
            limit = Math.min(expectLines, logConfig.getMaxDetailLines());
        }
        return buildLogInfo(deviceId, limit);
    }

    /**
     * 获取日志文件资源
     * 
     * @param deviceId 设备ID
     * @return 日志文件的Resource对象，如果文件不存在则返回null
     */
    public Resource getLogFileResource(String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return null;
        }
        String sanitizedId = sanitizeDeviceId(deviceId);
        if (StringUtils.isBlank(sanitizedId)) {
            return null;
        }
        Path mergedFile = Paths.get(logConfig.getBaseDir(), sanitizedId, logConfig.getMergedFileName());
        if (!Files.exists(mergedFile) || !Files.isRegularFile(mergedFile)) {
            return null;
        }
        return new FileSystemResource(mergedFile);
    }

    private UserLogInfo buildLogInfo(String deviceId, int maxLines) {
        if (StringUtils.isBlank(deviceId)) {
            return new UserLogInfo(false, null, 0L, "0 B", null, new ArrayList<>());
        }
        String sanitizedId = sanitizeDeviceId(deviceId);
        if (StringUtils.isBlank(sanitizedId)) {
            return new UserLogInfo(false, logConfig.getMergedFileName(), 0L, "0 B", null, new ArrayList<>());
        }
        Path mergedFile = Paths.get(logConfig.getBaseDir(), sanitizedId, logConfig.getMergedFileName());
        if (!Files.exists(mergedFile) || !Files.isRegularFile(mergedFile)) {
            return new UserLogInfo(false, logConfig.getMergedFileName(), 0L, "0 B", null, new ArrayList<>());
        }
        try {
            long size = Files.size(mergedFile);
            FileTime lastModified = Files.getLastModifiedTime(mergedFile);
            List<String> lines = tail(mergedFile, maxLines);
            return new UserLogInfo(true,
                    logConfig.getMergedFileName(),
                    size,
                    formatFileSize(size),
                    LocalDateTime.ofInstant(lastModified.toInstant(), ZoneId.systemDefault()),
                    lines);
        } catch (IOException e) {
            log.error("读取日志信息失败, deviceId:{}", deviceId, e);
            return new UserLogInfo(false, logConfig.getMergedFileName(), 0L, "0 B", null, new ArrayList<>());
        }
    }

    private List<String> tail(Path path, int maxLines) throws IOException {
        Deque<String> deque = new ArrayDeque<>();
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                deque.addLast(line);
                if (deque.size() > maxLines) {
                    deque.removeFirst();
                }
            }
        }
        return new ArrayList<>(deque);
    }

    private String sanitizeDeviceId(String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return null;
        }
        return deviceId.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String safeFileName(String originalFilename) {
        if (StringUtils.isBlank(originalFilename)) {
            return "log.txt";
        }
        String fileName = Paths.get(originalFilename).getFileName().toString();
        return fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private String buildHeader(String userId, String deviceId, String originalFilename) {
        StringBuilder sb = new StringBuilder();
        sb.append(System.lineSeparator());
        sb.append("===== 上传日志 =====").append(System.lineSeparator());
        if (StringUtils.isNotBlank(userId)) {
            sb.append("用户: ").append(userId).append(" | ");
        }
        sb.append("设备: ").append(StringUtils.isBlank(deviceId) ? "unknown" : deviceId);
        sb.append(" | 文件: ").append(originalFilename);
        sb.append(" | 时间: ")
                .append(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(LocalDateTime.now()));
        sb.append(System.lineSeparator());
        return sb.toString();
    }

    private String formatFileSize(long size) {
        if (size < 1024) {
            return size + " B";
        } else if (size < 1024 * 1024) {
            return String.format("%.2f KB", size / 1024.0);
        } else if (size < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", size / (1024.0 * 1024));
        } else {
            return String.format("%.2f GB", size / (1024.0 * 1024 * 1024));
        }
    }
}
