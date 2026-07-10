package com.voicethink.api.config;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;

@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "app.transcript")
public class TranscriptConfig {

    private boolean enabled = true;

    private String baseDir = "data/transcripts";

    private String pendingDir = "data/transcript_pending";

    private String mergedDir = "data/transcript_merged";

    private boolean autoProcessOnUpload = true;

    private int maxWorkers = 2;

    /** 单文件达到此秒数则立即单独转写（不再等待合并），默认 8 分钟 */
    private int immediateTranscribeSec = 480;

    /** 合并批次目标时长（秒），默认 10 分钟 */
    private int targetBatchSec = 600;

    /** 批次累计达到此秒数即触发合并转写，默认 9 分钟 */
    private int minBatchSec = 540;

    /** 队列入库后超过此秒数无新文件则强制 flush，默认 5 分钟 */
    private int idleFlushSec = 300;

    @PostConstruct
    public void init() {
        log.info("TranscriptConfig: enabled={}, targetBatchSec={}, minBatchSec={}, idleFlushSec={}",
                enabled, targetBatchSec, minBatchSec, idleFlushSec);
    }
}
