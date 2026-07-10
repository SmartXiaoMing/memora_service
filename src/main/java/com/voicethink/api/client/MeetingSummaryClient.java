package com.voicethink.api.client;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.config.IntegrationConfig;
import com.voicethink.api.model.UserInfo;
import com.voicethink.api.utils.Coder;
import com.voicethink.api.utils.JsonUtils;
import com.voicethink.api.utils.RestClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
public class MeetingSummaryClient {

    private RestClient restClient = new RestClient();

    @Autowired
    private AudioConfig audioConfig;

    @Autowired
    private IntegrationConfig integrationConfig;

    public void uploadLongAudio(String deviceId, MultipartFile audioFile) {
        boolean wireless = true;
        try {
            String url = integrationConfig.getMeetingSummaryLongAudioUrl();
            if (url == null || url.isBlank()) {
                throw new IllegalStateException("meeting summary long audio url not configured");
            }

            Map<String, String> headers = new HashMap<>();
            String idcHeader = audioConfig.getIdcTokenHeader();
            if (idcHeader == null || idcHeader.isBlank()) {
                idcHeader = "X-Idc-Token";
            }
            headers.put(idcHeader, audioConfig.getIdcToken());
            Map<String, String> map = new HashMap<>();
            Map<String, UserInfo> didUserMap = audioConfig.getDeviceUserMap();
            UserInfo userInfo = didUserMap.getOrDefault(deviceId, UserInfo.unknown);
            map.put("cas:uid", userInfo.getUid());
            map.put("cas:user", userInfo.getUid());
            map.put("cas:name", userInfo.getUid());
            map.put("cas:type", "sso");
            map.put("cas:displayName", userInfo.getUserName());
            map.put("cas:departmentName", "default");
            map.put("cas:email", userInfo.getEmail());
            map.put("cas:externalId", userInfo.getExternalId());
            map.put("cas:avatar", "");
            map.put("sdkRemark", "");
            headers.put("x-idc-userdetail", Coder.from(JsonUtils.toJsonString(map)).asBase64());

            // 构建表单参数
            Map<String, Object> formParams = new HashMap<>();
            formParams.put("wireless", String.valueOf(wireless));
            formParams.put("device_id", deviceId);

            // 获取文件内容
            byte[] fileBytes = audioFile.getBytes();
            String filename = audioFile.getOriginalFilename();

            // 调用RestClient的postFile方法上传文件
            String response = restClient.postFile(url, headers, formParams, filename, "file", fileBytes);
            log.info("上传长音频文件成功，设备ID: {}, 无线: {}, 文件名: {}, 响应: {}",
                    deviceId, wireless, filename, response);

        } catch (IOException e) {
            log.error("上传长音频文件失败，设备ID: {}, 无线: {}, 文件名: {}",
                    deviceId, wireless, audioFile.getOriginalFilename(), e);
            throw new RuntimeException("上传长音频文件失败", e);
        }
    }
}
