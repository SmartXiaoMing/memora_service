package com.voicethink.api.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;

/**
 * API配置
 */
@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "app.api")
public class ApiConfig {

    /**
     * API Token
     */
    private String token;

    @PostConstruct
    public void init() {
        log.info("=== ApiConfig 初始化 ===");
        if (token != null && !token.isEmpty()) {
            log.info("API Token已配置");
        } else {
            log.warn("API Token未配置，认证功能将不可用");
        }
    }
}
