package com.voicethink.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
public class DeviceMessageRequest {
    
    @NotBlank(message = "device_id不能为空")
    @JsonProperty("device_id")
    private String deviceId;
    
    @NotBlank(message = "content不能为空")
    private String content;
}