package com.voicethink.api.service.transcript;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.config.TranscriptConfig;
import com.voicethink.api.model.UserInfo;
import com.voicethink.api.model.transcript.TranscriptJobSummary;
import com.voicethink.api.model.transcript.TranscriptResult;
import com.voicethink.api.utils.JsonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
public class TranscriptJobService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";

    private final TranscriptConfig transcriptConfig;
    private final AudioConfig audioConfig;
    private final TranscriptProcessor transcriptProcessor;
    private final Executor transcriptExecutor;

    public TranscriptJobService(TranscriptConfig transcriptConfig,
            AudioConfig audioConfig,
            TranscriptProcessor transcriptProcessor,
            @Qualifier("transcriptExecutor") Executor transcriptExecutor) {
        this.transcriptConfig = transcriptConfig;
        this.audioConfig = audioConfig;
        this.transcriptProcessor = transcriptProcessor;
        this.transcriptExecutor = transcriptExecutor;
    }

    /**
     * 提交转写任务（单文件或合并批次）
     */
    public String submitJob(String deviceId, Path audioFilePath, List<String> sourceFileNames) {
        if (!transcriptConfig.isEnabled()) {
            log.info("转写功能已禁用，跳过: {}", audioFilePath);
            return null;
        }

        String jobId = buildJobId(deviceId, audioFilePath.getFileName().toString());
        UserInfo userInfo = audioConfig.getUserInfoByDid(deviceId);

        TranscriptResult pending = new TranscriptResult();
        pending.setJobId(jobId);
        pending.setDeviceId(deviceId);
        pending.setUserId(userInfo != null ? userInfo.getUid() : deviceId);
        pending.setUserName(userInfo != null ? userInfo.getUserName() : deviceId);
        pending.setAudioFileName(audioFilePath.getFileName().toString());
        pending.setAudioFilePath(audioFilePath.toAbsolutePath().toString());
        pending.setSourceFileNames(sourceFileNames != null ? new ArrayList<>(sourceFileNames) : List.of());
        pending.setMerged(sourceFileNames != null && sourceFileNames.size() > 1);
        pending.setStatus(STATUS_PENDING);
        pending.setCreatedAt(LocalDateTime.now());

        saveResult(pending);
        CompletableFuture.runAsync(() -> processJob(jobId), transcriptExecutor);
        return jobId;
    }

    public String submitJob(String deviceId, Path audioFilePath) {
        return submitJob(deviceId, audioFilePath,
                List.of(audioFilePath.getFileName().toString()));
    }

    public void processJobAsync(String jobId) {
        CompletableFuture.runAsync(() -> processJob(jobId), transcriptExecutor);
    }

    public TranscriptResult processJob(String jobId) {
        TranscriptResult existing = loadResult(jobId);
        if (existing == null) {
            throw new IllegalArgumentException("任务不存在: " + jobId);
        }
        if (STATUS_COMPLETED.equals(existing.getStatus())) {
            return existing;
        }

        existing.setStatus(STATUS_PROCESSING);
        existing.setErrorMessage(null);
        saveResult(existing);

        Path audioPath = Paths.get(existing.getAudioFilePath());
        try {
            if (!Files.exists(audioPath)) {
                throw new IOException("音频文件不存在: " + audioPath);
            }
            TranscriptResult processed = transcriptProcessor.processAudio(
                    audioPath,
                    existing.getDeviceId(),
                    existing.getUserId(),
                    existing.getUserName(),
                    existing.getSourceFileNames());
            processed.setJobId(jobId);
            processed.setStatus(STATUS_COMPLETED);
            processed.setCreatedAt(existing.getCreatedAt());
            processed.setCompletedAt(LocalDateTime.now());
            saveResult(processed);
            log.info("转写任务完成: jobId={}", jobId);
            return processed;
        } catch (Exception e) {
            log.error("转写任务失败: jobId={}", jobId, e);
            existing.setStatus(STATUS_FAILED);
            existing.setErrorMessage(e.getMessage());
            existing.setCompletedAt(LocalDateTime.now());
            saveResult(existing);
            return existing;
        }
    }

    public TranscriptResult getResult(String jobId) {
        return loadResult(jobId);
    }

    public List<TranscriptJobSummary> listAllSummaries() {
        Path baseDir = Paths.get(transcriptConfig.getBaseDir());
        if (!Files.exists(baseDir)) {
            return Collections.emptyList();
        }

        List<TranscriptJobSummary> summaries = new ArrayList<>();
        try (Stream<Path> deviceDirs = Files.list(baseDir)) {
            deviceDirs.filter(Files::isDirectory).forEach(deviceDir -> {
                try (Stream<Path> files = Files.list(deviceDir)) {
                    files.filter(p -> p.getFileName().toString().endsWith(".json"))
                            .filter(p -> !p.getFileName().toString().endsWith(".status.json"))
                            .forEach(jsonFile -> {
                                TranscriptResult r = loadResultFromPath(jsonFile);
                                if (r != null) {
                                    summaries.add(toSummary(r));
                                }
                            });
                } catch (IOException e) {
                    log.warn("列出转写文件失败: {}", deviceDir, e);
                }
            });
        } catch (IOException e) {
            log.error("列出转写目录失败", e);
        }

        summaries.sort(Comparator.comparing(
                TranscriptJobSummary::getCreatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return summaries;
    }

    public List<TranscriptJobSummary> listByDevice(String deviceId) {
        return listAllSummaries().stream()
                .filter(s -> deviceId.equals(s.getDeviceId()))
                .collect(Collectors.toList());
    }

    private TranscriptJobSummary toSummary(TranscriptResult r) {
        TranscriptJobSummary s = new TranscriptJobSummary();
        s.setJobId(r.getJobId());
        s.setDeviceId(r.getDeviceId());
        s.setUserId(r.getUserId());
        s.setUserName(r.getUserName());
        s.setAudioFileName(r.getAudioFileName());
        s.setMerged(r.getMerged());
        s.setSourceFileNames(r.getSourceFileNames());
        s.setStatus(r.getStatus());
        s.setErrorMessage(r.getErrorMessage());
        s.setUtteranceCount(r.getTranscript() != null ? r.getTranscript().size() : 0);
        s.setCreatedAt(r.getCreatedAt());
        s.setCompletedAt(r.getCompletedAt());
        return s;
    }

    private void saveResult(TranscriptResult result) {
        try {
            Path dir = Paths.get(transcriptConfig.getBaseDir(), result.getDeviceId());
            Files.createDirectories(dir);
            Path target = dir.resolve(result.getJobId() + ".json");
            Files.writeString(target, JsonUtils.toJsonString(result, true),
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException("保存转写结果失败: " + result.getJobId(), e);
        }
    }

    private TranscriptResult loadResult(String jobId) {
        int idx = jobId.indexOf('@');
        if (idx <= 0) {
            return findResultByScanning(jobId);
        }
        String deviceId = jobId.substring(0, idx);
        Path path = Paths.get(transcriptConfig.getBaseDir(), deviceId, jobId + ".json");
        return loadResultFromPath(path);
    }

    private TranscriptResult findResultByScanning(String jobId) {
        Path baseDir = Paths.get(transcriptConfig.getBaseDir());
        if (!Files.exists(baseDir)) {
            return null;
        }
        try (Stream<Path> deviceDirs = Files.list(baseDir)) {
            for (Path deviceDir : deviceDirs.filter(Files::isDirectory).toList()) {
                Path candidate = deviceDir.resolve(jobId + ".json");
                TranscriptResult result = loadResultFromPath(candidate);
                if (result != null) {
                    return result;
                }
            }
        } catch (IOException e) {
            log.warn("扫描转写任务失败: {}", jobId, e);
        }
        return null;
    }

    private TranscriptResult loadResultFromPath(Path path) {
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return JsonUtils.toObject(Files.readString(path), TranscriptResult.class);
        } catch (Exception e) {
            log.warn("读取转写结果失败: {}", path, e);
            return null;
        }
    }

    static String buildJobId(String deviceId, String fileName) {
        String safeName = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return deviceId + "@" + safeName;
    }
}
