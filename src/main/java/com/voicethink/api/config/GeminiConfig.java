package com.voicethink.api.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;

@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "app.gemini")
public class GeminiConfig {

    private boolean enabled = true;

    /** 测试模式：不调用真实 Gemini，返回模拟逐字稿 */
    private boolean mockEnabled = false;

    private String apiKey = "";

    private String baseUrl = "";

    private String model = "gemini-2.5-pro";

    private String providerHeader = "vertex_ai";

    /** 请求超时（毫秒） */
    private int timeoutMs = 600000;

    @PostConstruct
    public void init() {
        log.info("GeminiConfig: enabled={}, mockEnabled={}, model={}, baseUrlConfigured={}",
                enabled, mockEnabled, model, baseUrl != null && !baseUrl.isBlank());
    }

    public boolean isConfigured() {
        return mockEnabled || (apiKey != null && !apiKey.isBlank()
                && baseUrl != null && !baseUrl.isBlank());
    }

    public String normalizedBaseUrl() {
        if (baseUrl == null) {
            return "";
        }
        String url = baseUrl.trim();
        if (url.contains("/chat/completions")) {
            url = url.substring(0, url.indexOf("/chat/completions"));
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
}
