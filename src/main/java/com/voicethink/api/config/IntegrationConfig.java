package com.voicethink.api.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 外部服务集成配置
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "app.integration")
public class IntegrationConfig {

    private String messagingWebhookUrl = "";

    private String meetingSummaryUploadUrl = "";

    private String meetingSummaryLongAudioUrl = "";
}
