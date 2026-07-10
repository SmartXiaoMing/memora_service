package com.voicethink.api.model.transcript;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TranscriptJobSummary {
    private String jobId;
    private String deviceId;
    private String userId;
    private String userName;
    private String audioFileName;
    private Boolean merged;
    private List<String> sourceFileNames;
    private String status;
    private String errorMessage;
    private int utteranceCount;
    private LocalDateTime createdAt;
    private LocalDateTime completedAt;
}
