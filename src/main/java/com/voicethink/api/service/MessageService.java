package com.voicethink.api.service;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.config.IntegrationConfig;
import com.voicethink.api.model.FeishuMessageRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Service
public class MessageService {
    
    @Autowired
    private AudioConfig audioConfig;

    @Autowired
    private IntegrationConfig integrationConfig;
    
    private final RestTemplate restTemplate = new RestTemplate();
    
    /**
     * 根据设备ID获取用户ID
     */
    public String getUserIdByDeviceId(String deviceId) {
        if (StringUtils.isBlank(deviceId)) {
            return null;
        }
        
        if (audioConfig.getDeviceUserMap() == null) {
            return null;
        }
        
        var userInfo = audioConfig.getDeviceUserMap().get(deviceId);
        return userInfo != null ? userInfo.getUid() : null;
    }
    
    /**
     * 发送消息到 IM  webhook
     */
    public boolean sendFeishuMessage(String userId, String content) {
        try {
            if (StringUtils.isBlank(userId) || StringUtils.isBlank(content)) {
                log.warn("sendFeishuMessage invalid params, userId:{}, content:{}", userId, content);
                return false;
            }

            String webhookUrl = integrationConfig.getMessagingWebhookUrl();
            if (StringUtils.isBlank(webhookUrl)) {
                log.warn("messaging webhook url not configured");
                return false;
            }
            
            FeishuMessageRequest request = new FeishuMessageRequest();
            request.setUserId(userId);
            request.setContent(content);
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            
            HttpEntity<FeishuMessageRequest> entity = new HttpEntity<>(request, headers);
            
            log.info("sending feishu message, userId:{}, content:{}", userId, content);
            
            ResponseEntity<String> response = restTemplate.postForEntity(
                webhookUrl, entity, String.class);
            
            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("feishu message sent successfully, userId:{}, response:{}", userId, response.getBody());
                return true;
            } else {
                log.error("failed to send feishu message, userId:{}, statusCode:{}, response:{}", 
                    userId, response.getStatusCode(), response.getBody());
                return false;
            }
            
        } catch (Exception e) {
            log.error("error sending feishu message, userId:{}, content:{}", userId, content, e);
            return false;
        }
    }
    
    /**
     * 处理设备消息：根据device_id找到user_id并发送消息
     */
    public boolean processDeviceMessage(String deviceId, String content) {
        try {
            log.info("processing device message, deviceId:{}, content:{}", deviceId, content);
            
            String userId = getUserIdByDeviceId(deviceId);
            if (StringUtils.isBlank(userId)) {
                log.warn("no user mapping found for device_id:{}", deviceId);
                return false;
            }
            
            return sendFeishuMessage(userId, content);
            
        } catch (Exception e) {
            log.error("error processing device message, deviceId:{}, content:{}", deviceId, content, e);
            return false;
        }
    }
}