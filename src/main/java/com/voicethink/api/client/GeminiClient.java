package com.voicethink.api.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.voicethink.api.config.GeminiConfig;
import com.voicethink.api.utils.RestClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gemini 多模态 API 客户端（OpenAI 兼容格式，经 Mify/Vertex AI 代理）
 */
@Slf4j
@Component
public class GeminiClient {

    private final GeminiConfig geminiConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeminiClient(GeminiConfig geminiConfig) {
        this.geminiConfig = geminiConfig;
    }

    /**
     * 调用 Gemini chat/completions，content 为多模态 blocks
     */
    public String chatCompletion(List<Map<String, Object>> contentBlocks) {
        if (geminiConfig.isMockEnabled()) {
            throw new IllegalStateException("Mock mode should be handled by TranscriptProcessor");
        }
        if (!geminiConfig.isConfigured()) {
            throw new IllegalStateException("Gemini API 未配置，请设置 app.gemini.api-key 和 app.gemini.base-url");
        }

        String url = geminiConfig.normalizedBaseUrl() + "/chat/completions";

        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", geminiConfig.getModel());
        body.put("temperature", 0);

        ArrayNode messages = objectMapper.createArrayNode();
        ObjectNode userMessage = objectMapper.createObjectNode();
        userMessage.put("role", "user");
        userMessage.set("content", objectMapper.valueToTree(contentBlocks));
        messages.add(userMessage);
        body.set("messages", messages);

        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", "Bearer " + geminiConfig.getApiKey().trim());
        headers.put("Content-Type", "application/json");
        if (geminiConfig.getProviderHeader() != null && !geminiConfig.getProviderHeader().isBlank()) {
            headers.put("X-Model-Provider-Id", geminiConfig.getProviderHeader());
        }

        RestClient restClient = new RestClient(geminiConfig.getTimeoutMs(), false);
        String requestJson;
        try {
            requestJson = objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new RuntimeException("构建 Gemini 请求失败", e);
        }

        log.info("调用 Gemini API: model={}, url={}", geminiConfig.getModel(), url);
        String responseJson = restClient.post(url, requestJson, headers);
        log.debug("Gemini 响应长度: {}", responseJson != null ? responseJson.length() : 0);

        try {
            JsonNode root = objectMapper.readTree(responseJson);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (content.isMissingNode() || content.isNull()) {
                throw new RuntimeException("Gemini 响应缺少 content: " + truncate(responseJson, 500));
            }
            return content.asText();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("解析 Gemini 响应失败: " + truncate(responseJson, 500), e);
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "null";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
