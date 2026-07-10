package com.voicethink.api.model.transcript;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class TranscriptPendingQueue {
    private String deviceId;
    private List<PendingEntry> entries = new ArrayList<>();

    @Data
    public static class PendingEntry {
        private String fileName;
        private String filePath;
        private double durationSec;
        private LocalDateTime addedAt;
    }

    public double totalDurationSec() {
        return entries.stream().mapToDouble(PendingEntry::getDurationSec).sum();
    }
}
