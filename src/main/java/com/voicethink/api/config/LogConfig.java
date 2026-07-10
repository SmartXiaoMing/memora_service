package com.voicethink.api.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;

/**
 * 日志上传配置
 */
@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "app.log")
public class LogConfig {

    /**
     * 用户日志根目录
     */
    private String baseDir = "data/logs";

    /**
     * 是否合并到单一文件
     */
    private boolean mergeEnabled = true;

    /**
     * 合并文件名称
     */
    private String mergedFileName = "combined.log";

    /**
     * 是否保留原始上传文件
     */
    private boolean keepOriginalFile = true;

    /**
     * 列表页预览行数
     */
    private int previewLines = 20;

    /**
     * 详情请求默认最大行数
     */
    private int detailLines = 200;

    /**
     * 详情请求允许的最大行数
     */
    private int maxDetailLines = 2000;

    @PostConstruct
    public void init() {
        log.info("=== LogConfig 初始化 ===");
        log.info("Log base dir: {}", baseDir);
        log.info("Merge enabled: {}", mergeEnabled);
        log.info("Merged file name: {}", mergedFileName);
        log.info("Keep original file: {}", keepOriginalFile);
        log.info("Preview lines: {}", previewLines);
        log.info("Detail lines: {}", detailLines);
        log.info("Max detail lines: {}", maxDetailLines);
    }
}
