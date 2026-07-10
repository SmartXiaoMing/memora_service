package com.voicethink.api.model.transcript;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TranscriptResult {
    private String jobId;
    private String deviceId;
    private String userId;
    private String userName;
    private String audioFileName;
    private String audioFilePath;
    private Long audioFileSize;
    private String sceneId;
    private Double durationSec;
    private List<String> sourceFileNames = new ArrayList<>();
    private Boolean merged;
    private String status;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
    private List<TranscriptUtterance> transcript = new ArrayList<>();
    private List<String> uncertainties = new ArrayList<>();
    private String plainText;
}
