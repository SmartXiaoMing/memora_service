package com.voicethink.api.service.transcript;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 使用 ffmpeg 合并多段音频
 */
@Slf4j
@Service
public class AudioMergeService {

    /**
     * 将多个音频文件合并为一个 wav 文件
     */
    public Path mergeToWav(Path outputPath, List<Path> sources) throws IOException, InterruptedException {
        if (sources == null || sources.isEmpty()) {
            throw new IllegalArgumentException("合并源文件不能为空");
        }
        if (sources.size() == 1) {
            return sources.get(0);
        }

        Files.createDirectories(outputPath.getParent());
        Path listFile = Files.createTempFile("ffmpeg_concat_", ".txt");
        try {
            List<String> lines = new ArrayList<>();
            for (Path src : sources) {
                String escaped = src.toAbsolutePath().toString().replace("'", "'\\''");
                lines.add("file '" + escaped + "'");
            }
            Files.write(listFile, lines, StandardCharsets.UTF_8);

            ProcessBuilder pb = new ProcessBuilder(
                    "ffmpeg", "-y", "-f", "concat", "-safe", "0",
                    "-i", listFile.toAbsolutePath().toString(),
                    "-c:a", "pcm_s16le", "-ar", "16000", "-ac", "1",
                    outputPath.toAbsolutePath().toString());
            pb.redirectErrorStream(true);
            Process process = pb.start();
            try (var in = process.getInputStream()) {
                in.transferTo(java.io.OutputStream.nullOutputStream());
            }
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("ffmpeg 合并超时");
            }
            if (process.exitValue() != 0 || !Files.exists(outputPath)) {
                throw new IOException("ffmpeg 合并失败, exit=" + process.exitValue());
            }
            log.info("音频合并完成: {} files -> {}", sources.size(), outputPath);
            return outputPath;
        } finally {
            Files.deleteIfExists(listFile);
        }
    }
}
