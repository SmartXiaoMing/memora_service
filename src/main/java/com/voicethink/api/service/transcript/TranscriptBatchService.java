package com.voicethink.api.service.transcript;

import com.voicethink.api.config.TranscriptConfig;
import com.voicethink.api.model.transcript.TranscriptPendingQueue;
import com.voicethink.api.utils.JsonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 短音频合并批次：尽可能凑近 10 分钟再调用大模型转写
 */
@Slf4j
@Service
public class TranscriptBatchService {

    private static final String QUEUE_FILE = "queue.json";

    private final TranscriptConfig transcriptConfig;
    private final TranscriptJobService transcriptJobService;
    private final AudioMergeService audioMergeService;

    public TranscriptBatchService(TranscriptConfig transcriptConfig,
            TranscriptJobService transcriptJobService,
            AudioMergeService audioMergeService) {
        this.transcriptConfig = transcriptConfig;
        this.transcriptJobService = transcriptJobService;
        this.audioMergeService = audioMergeService;
    }

    /**
     * 上传完成后调用：大文件立即转写，小文件进入合并队列
     */
    public synchronized String onAudioUploaded(String deviceId, Path audioPath) {
        if (!transcriptConfig.isEnabled() || !transcriptConfig.isAutoProcessOnUpload()) {
            return null;
        }

        double durationSec = AudioDurationUtil.getDurationSec(audioPath);
        log.info("收到音频, deviceId={}, file={}, durationSec={}", deviceId,
                audioPath.getFileName(), durationSec);

        if (durationSec >= transcriptConfig.getImmediateTranscribeSec()) {
            log.info("音频时长 >= {}s，立即单独转写", transcriptConfig.getImmediateTranscribeSec());
            return transcriptJobService.submitJob(deviceId, audioPath, List.of(audioPath.getFileName().toString()));
        }

        TranscriptPendingQueue queue = loadQueue(deviceId);
        TranscriptPendingQueue.PendingEntry entry = new TranscriptPendingQueue.PendingEntry();
        entry.setFileName(audioPath.getFileName().toString());
        entry.setFilePath(audioPath.toAbsolutePath().toString());
        entry.setDurationSec(durationSec);
        entry.setAddedAt(LocalDateTime.now());
        queue.getEntries().add(entry);
        saveQueue(deviceId, queue);

        return tryFlushBatch(deviceId, false);
    }

    /** 供测试或管理接口强制 flush */
    public synchronized String flushPendingNow(String deviceId) {
        return tryFlushBatch(deviceId, true);
    }

    @Scheduled(fixedDelayString = "${app.transcript.idle-check-interval-ms:60000}")
    public void idleFlushAllDevices() {
        Path pendingRoot = Paths.get(transcriptConfig.getPendingDir());
        if (!Files.exists(pendingRoot)) {
            return;
        }
        try (Stream<Path> dirs = Files.list(pendingRoot)) {
            dirs.filter(Files::isDirectory).forEach(dir -> {
                String deviceId = dir.getFileName().toString();
                try {
                    tryFlushBatch(deviceId, false);
                } catch (Exception e) {
                    log.warn("idle flush 失败: deviceId={}", deviceId, e);
                }
            });
        } catch (IOException e) {
            log.warn("扫描 pending 目录失败", e);
        }
    }

    private synchronized String tryFlushBatch(String deviceId, boolean force) {
        TranscriptPendingQueue queue = loadQueue(deviceId);
        if (queue.getEntries().isEmpty()) {
            return null;
        }

        double total = queue.totalDurationSec();
        boolean reachedMin = total >= transcriptConfig.getMinBatchSec();
        boolean reachedTarget = total >= transcriptConfig.getTargetBatchSec();
        boolean idle = isIdle(queue);

        if (!force && !reachedMin && !reachedTarget && !idle) {
            log.info("批次未达触发条件, deviceId={}, totalSec={}, pending={}",
                    deviceId, total, queue.getEntries().size());
            return null;
        }

        if (!force && !reachedMin && idle && total > 0) {
            log.info("idle flush, deviceId={}, totalSec={}", deviceId, total);
        } else if (reachedTarget || reachedMin) {
            log.info("批次达标 flush, deviceId={}, totalSec={}", deviceId, total);
        }

        List<TranscriptPendingQueue.PendingEntry> toProcess = selectEntriesForBatch(queue);
        if (toProcess.isEmpty()) {
            return null;
        }

        List<String> sourceNames = toProcess.stream().map(TranscriptPendingQueue.PendingEntry::getFileName).toList();
        List<Path> sourcePaths = toProcess.stream().map(e -> Paths.get(e.getFilePath())).toList();

        queue.getEntries().removeAll(toProcess);
        saveQueue(deviceId, queue);

        try {
            Path audioForJob;
            if (sourcePaths.size() == 1) {
                audioForJob = sourcePaths.get(0);
            } else {
                String mergedName = "batch_" + System.currentTimeMillis() + ".wav";
                Path mergedPath = Paths.get(transcriptConfig.getMergedDir(), deviceId, mergedName);
                audioForJob = audioMergeService.mergeToWav(mergedPath, sourcePaths);
            }
            return transcriptJobService.submitJob(deviceId, audioForJob, sourceNames);
        } catch (Exception e) {
            log.error("合并/提交转写失败, deviceId={}", deviceId, e);
            queue.getEntries().addAll(0, toProcess);
            saveQueue(deviceId, queue);
            return null;
        }
    }

    /**
     * 选取本批次文件：尽可能接近 targetBatchSec，不超过 targetBatchSec
     */
    private List<TranscriptPendingQueue.PendingEntry> selectEntriesForBatch(TranscriptPendingQueue queue) {
        List<TranscriptPendingQueue.PendingEntry> selected = new ArrayList<>();
        double acc = 0;
        int target = transcriptConfig.getTargetBatchSec();

        for (TranscriptPendingQueue.PendingEntry entry : queue.getEntries()) {
            if (acc + entry.getDurationSec() > target && !selected.isEmpty()) {
                break;
            }
            selected.add(entry);
            acc += entry.getDurationSec();
            if (acc >= target) {
                break;
            }
        }

        if (selected.isEmpty() && !queue.getEntries().isEmpty()) {
            selected.add(queue.getEntries().get(0));
        }
        return selected;
    }

    private boolean isIdle(TranscriptPendingQueue queue) {
        LocalDateTime oldest = queue.getEntries().stream()
                .map(TranscriptPendingQueue.PendingEntry::getAddedAt)
                .min(LocalDateTime::compareTo)
                .orElse(null);
        if (oldest == null) {
            return false;
        }
        long idleSec = ChronoUnit.SECONDS.between(oldest, LocalDateTime.now());
        return idleSec >= transcriptConfig.getIdleFlushSec();
    }

    private Path queuePath(String deviceId) {
        return Paths.get(transcriptConfig.getPendingDir(), deviceId, QUEUE_FILE);
    }

    private TranscriptPendingQueue loadQueue(String deviceId) {
        Path path = queuePath(deviceId);
        if (!Files.exists(path)) {
            TranscriptPendingQueue q = new TranscriptPendingQueue();
            q.setDeviceId(deviceId);
            return q;
        }
        try {
            TranscriptPendingQueue q = JsonUtils.toObject(Files.readString(path), TranscriptPendingQueue.class);
            if (q.getEntries() == null) {
                q.setEntries(new ArrayList<>());
            }
            q.setDeviceId(deviceId);
            return q;
        } catch (Exception e) {
            log.warn("读取队列失败, deviceId={}", deviceId, e);
            TranscriptPendingQueue q = new TranscriptPendingQueue();
            q.setDeviceId(deviceId);
            return q;
        }
    }

    private void saveQueue(String deviceId, TranscriptPendingQueue queue) throws RuntimeException {
        try {
            Path path = queuePath(deviceId);
            Files.createDirectories(path.getParent());
            if (queue.getEntries().isEmpty()) {
                Files.deleteIfExists(path);
            } else {
                Files.writeString(path, JsonUtils.toJsonString(queue, true),
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
        } catch (IOException e) {
            throw new RuntimeException("保存 pending 队列失败: " + deviceId, e);
        }
    }
}
