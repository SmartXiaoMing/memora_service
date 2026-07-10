package com.voicethink.api.model.transcript;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TranscriptUtterance {
    private Double startSec;
    private Double endSec;
    private String speaker;
    private String mapsTo;
    private String text;
}
