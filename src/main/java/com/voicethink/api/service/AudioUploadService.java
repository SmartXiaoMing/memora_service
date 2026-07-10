package com.voicethink.api.service;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.config.TranscriptConfig;
import com.voicethink.api.service.transcript.TranscriptBatchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

@Slf4j
@Service
public class AudioUploadService {

    @Autowired
    private AudioConfig audioConfig;

    @Autowired(required = false)
    private TranscriptBatchService transcriptBatchService;

    @Autowired
    private TranscriptConfig transcriptConfig;

    public Path saveAndScheduleTranscript(String deviceId, MultipartFile audioFile) throws Exception {
        Path deviceDir = Paths.get(audioConfig.getBaseDir(), deviceId);
        Files.createDirectories(deviceDir);

        String originalFilename = audioFile.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            originalFilename = "audio_" + System.currentTimeMillis() + ".wav";
        }
        originalFilename = Paths.get(originalFilename).getFileName().toString();
        Path target = deviceDir.resolve(originalFilename);

        try (InputStream in = audioFile.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }

        log.info("saved audio file, deviceId:{}, path:{}", deviceId, target.toAbsolutePath());

        if (transcriptConfig.isEnabled() && transcriptConfig.isAutoProcessOnUpload()
                && transcriptBatchService != null) {
            String jobId = transcriptBatchService.onAudioUploaded(deviceId, target);
            if (jobId != null) {
                log.info("transcript scheduled, deviceId:{}, jobId:{}", deviceId, jobId);
            } else {
                log.info("audio queued for batch merge, deviceId:{}, file:{}", deviceId, originalFilename);
            }
        }

        return target;
    }
}
