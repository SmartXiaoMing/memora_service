package com.voicethink.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class FeishuMessageRequest {
    
    @JsonProperty("user_id")
    private String userId;
    
    private String content;
}