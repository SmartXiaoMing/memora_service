package com.voicethink.api.service.transcript;

import lombok.extern.slf4j.Slf4j;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * 使用 ffprobe 获取音频时长，失败时回退到启发式估算
 */
@Slf4j
public final class AudioDurationUtil {

    private AudioDurationUtil() {
    }

    public static double getDurationSec(Path audioPath) {
        Double ffprobe = probeWithFfprobe(audioPath);
        if (ffprobe != null && ffprobe > 0) {
            return ffprobe;
        }
        return estimateFromFile(audioPath);
    }

    private static Double probeWithFfprobe(Path audioPath) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "ffprobe",
                    "-v", "error",
                    "-show_entries", "format=duration",
                    "-of", "default=noprint_wrappers=1:nokey=1",
                    audioPath.toAbsolutePath().toString());
            pb.redirectErrorStream(true);
            Process process = pb.start();
            String output;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                output = reader.readLine();
            }
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            if (process.exitValue() != 0 || output == null || output.isBlank()) {
                return null;
            }
            return Double.parseDouble(output.trim());
        } catch (Exception e) {
            log.debug("ffprobe 不可用或解析失败: {}, {}", audioPath, e.getMessage());
            return null;
        }
    }

    static double estimateFromFile(Path audioPath) {
        try {
            long size = Files.size(audioPath);
            if (size <= 44) {
                return 1.0;
            }
            // 约 128kbps 比特率估算
            return Math.max(1.0, size / (16 * 1024.0));
        } catch (Exception e) {
            return 60.0;
        }
    }
}
