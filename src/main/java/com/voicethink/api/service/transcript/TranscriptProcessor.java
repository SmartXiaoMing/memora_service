package com.voicethink.api.service.transcript;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.voicethink.api.client.GeminiClient;
import com.voicethink.api.config.GeminiConfig;
import com.voicethink.api.model.transcript.TranscriptResult;
import com.voicethink.api.model.transcript.TranscriptUtterance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 整段音频逐字稿转写（无场景切分，经 Mify 调用 Gemini）
 */
@Slf4j
@Service
public class TranscriptProcessor {

    private static final Map<String, String> MIME_TYPES = Map.of(
            ".wav", "audio/wav",
            ".mp3", "audio/mpeg",
            ".m4a", "audio/mp4",
            ".ogg", "audio/ogg",
            ".flac", "audio/flac",
            ".aac", "audio/aac"
    );

    private final GeminiClient geminiClient;
    private final GeminiConfig geminiConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public TranscriptProcessor(GeminiClient geminiClient, GeminiConfig geminiConfig) {
        this.geminiClient = geminiClient;
        this.geminiConfig = geminiConfig;
    }

    public TranscriptResult processAudio(Path audioPath, String deviceId, String userId, String userName,
            List<String> sourceFileNames) {
        log.info("开始转写: deviceId={}, file={}, sources={}", deviceId, audioPath, sourceFileNames);

        TranscriptResult result = new TranscriptResult();
        result.setDeviceId(deviceId);
        result.setUserId(userId);
        result.setUserName(userName);
        result.setAudioFileName(audioPath.getFileName().toString());
        result.setAudioFilePath(audioPath.toAbsolutePath().toString());
        result.setSourceFileNames(sourceFileNames != null ? new ArrayList<>(sourceFileNames) : List.of());
        result.setMerged(sourceFileNames != null && sourceFileNames.size() > 1);

        try {
            result.setAudioFileSize(Files.size(audioPath));
        } catch (IOException e) {
            log.warn("无法读取文件大小: {}", audioPath, e);
        }

        double durationSec = AudioDurationUtil.getDurationSec(audioPath);
        result.setDurationSec(durationSec);

        if (geminiConfig.isMockEnabled()) {
            return buildMockResult(result);
        }

        if (!geminiConfig.isEnabled() || !geminiConfig.isConfigured()) {
            throw new IllegalStateException("转写未启用或未配置 Mify/Gemini API");
        }

        try {
            String prompt = TranscriptPrompts.verbatimPrompt(durationSec);
            String audioBase64 = Base64.getEncoder().encodeToString(Files.readAllBytes(audioPath));
            String mimeType = getMimeType(audioPath);

            List<Map<String, Object>> contentBlocks = new ArrayList<>();
            contentBlocks.add(Map.of(
                    "type", "text",
                    "text", prompt + "\n\n[Audio] 以下是需要转录的音频："
            ));
            contentBlocks.add(Map.of(
                    "type", "inline_data",
                    "inline_data", Map.of(
                            "mime_type", mimeType,
                            "data", audioBase64
                    )
            ));

            String responseText = geminiClient.chatCompletion(contentBlocks);
            parseTranscriptResponse(responseText, result);
            result.setPlainText(buildPlainText(result.getTranscript()));

            log.info("转写完成: file={}, utterances={}", audioPath.getFileName(),
                    result.getTranscript() != null ? result.getTranscript().size() : 0);
            return result;
        } catch (IOException e) {
            throw new RuntimeException("读取音频文件失败: " + audioPath, e);
        }
    }

    private void parseTranscriptResponse(String responseText, TranscriptResult result) {
        String jsonText = JsonExtractUtil.extractJsonFromResponse(responseText);
        try {
            JsonNode root = objectMapper.readTree(jsonText);

            List<TranscriptUtterance> utterances = new ArrayList<>();
            JsonNode transcriptNode = root.path("transcript");
            if (transcriptNode.isArray()) {
                for (JsonNode item : transcriptNode) {
                    TranscriptUtterance u = new TranscriptUtterance();
                    u.setStartSec(item.path("start_sec").asDouble(0));
                    u.setEndSec(item.path("end_sec").asDouble(0));
                    u.setSpeaker(item.path("speaker").asText("SPEAKER_01"));
                    if (item.has("maps_to")) {
                        u.setMapsTo(item.path("maps_to").asText(""));
                    }
                    u.setText(item.path("text").asText(""));
                    utterances.add(u);
                }
            }
            result.setTranscript(utterances);

            List<String> uncertainties = new ArrayList<>();
            JsonNode uncNode = root.path("uncertainties");
            if (uncNode.isArray()) {
                for (JsonNode u : uncNode) {
                    if (u.isTextual()) {
                        uncertainties.add(u.asText());
                    } else if (u.isObject() && u.has("issue")) {
                        uncertainties.add(u.path("issue").asText());
                    }
                }
            }
            result.setUncertainties(uncertainties);
        } catch (Exception e) {
            throw new RuntimeException("解析逐字稿 JSON 失败: " + truncate(jsonText, 300), e);
        }
    }

    private TranscriptResult buildMockResult(TranscriptResult result) {
        log.info("Mock 模式转写: {}", result.getAudioFileName());

        TranscriptUtterance u1 = new TranscriptUtterance();
        u1.setStartSec(0.0);
        u1.setEndSec(2.5);
        u1.setSpeaker("myself");
        u1.setText("嗯，这是测试录音的逐字稿内容。");

        TranscriptUtterance u2 = new TranscriptUtterance();
        u2.setStartSec(2.8);
        u2.setEndSec(5.0);
        u2.setSpeaker("SPEAKER_01");
        u2.setText("好的，收到。");

        result.setTranscript(List.of(u1, u2));
        result.setUncertainties(List.of());
        result.setPlainText(buildPlainText(result.getTranscript()));
        return result;
    }

    static String buildPlainText(List<TranscriptUtterance> utterances) {
        if (utterances == null || utterances.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (TranscriptUtterance u : utterances) {
            sb.append('[').append(formatTime(u.getStartSec())).append(']');
            sb.append(' ').append(u.getSpeaker() != null ? u.getSpeaker() : "?");
            sb.append(": ").append(u.getText() != null ? u.getText() : "").append('\n');
        }
        return sb.toString().trim();
    }

    private static String formatTime(Double sec) {
        if (sec == null) {
            return "00:00";
        }
        int total = (int) sec.doubleValue();
        return String.format("%02d:%02d", total / 60, total % 60);
    }

    static String getMimeType(Path audioPath) {
        String name = audioPath.getFileName().toString().toLowerCase();
        for (Map.Entry<String, String> e : MIME_TYPES.entrySet()) {
            if (name.endsWith(e.getKey())) {
                return e.getValue();
            }
        }
        return "audio/wav";
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "null";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
