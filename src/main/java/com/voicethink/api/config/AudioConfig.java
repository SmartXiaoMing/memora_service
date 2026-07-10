package com.voicethink.api.config;

import com.voicethink.api.model.DeviceInfoResponse;
import com.voicethink.api.model.UserInfo;
import com.voicethink.api.utils.JsonUtils;
import com.voicethink.api.utils.RestClient;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 录音配置
 */
@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "app.audio")
public class AudioConfig {
    
    /**
     * 上传目录 (base-dir)
     */
    private String baseDir = "data/audio";
    
    /**
     * 归档目录 (archive-dir)
     */
    private String archiveDir = "data/audio_archived";
    
    /**
     * 设备用户映射
     */
    private Map<String, UserInfo> deviceUserMap = new HashMap<>();
    
    /**
     * 设备信息API基础URL
     */
    private String deviceInfoApiUrl = "https://voicethink-app.prodx.xiaomi.com/api/device/info";
    
    /**
     * 设备列表API基础URL
     */
    private String deviceListApiUrl = "https://voicethink-app.prodx.xiaomi.com/api/device/list";
    
    /**
     * X-Server-Token
     */
    private String serverToken = "";
    
    /**
     * X-Midun-Idc-Token
     */
    private String midunIdcToken = "";
    
    @Autowired(required = false)
    private RestClient restClient;
    
    /**
     * API 获取的用户信息缓存，key为设备ID，value为缓存项（包含UserInfo和过期时间）
     */
    private final Map<String, CacheEntry> apiUserInfoCache = new ConcurrentHashMap<>();
    
    /**
     * API 获取的设备列表缓存，key为用户ID，value为缓存项（包含设备ID列表和过期时间）
     */
    private final Map<String, DeviceListCacheEntry> apiDeviceListCache = new ConcurrentHashMap<>();
    
    /**
     * 缓存过期时间：6小时（毫秒）
     */
    private static final long CACHE_EXPIRE_TIME_MS = 6 * 60 * 60 * 1000L;
    
    /**
     * 用户信息缓存项内部类
     */
    private static class CacheEntry {
        private final UserInfo userInfo;
        private final long expireTime;
        
        public CacheEntry(UserInfo userInfo, long expireTime) {
            this.userInfo = userInfo;
            this.expireTime = expireTime;
        }
        
        public UserInfo getUserInfo() {
            return userInfo;
        }
        
        public boolean isExpired() {
            return System.currentTimeMillis() > expireTime;
        }
    }
    
    /**
     * 设备列表缓存项内部类
     */
    private static class DeviceListCacheEntry {
        private final List<String> deviceIds;
        private final long expireTime;
        
        public DeviceListCacheEntry(List<String> deviceIds, long expireTime) {
            this.deviceIds = deviceIds;
            this.expireTime = expireTime;
        }
        
        public List<String> getDeviceIds() {
            return deviceIds;
        }
        
        public boolean isExpired() {
            return System.currentTimeMillis() > expireTime;
        }
    }
    
    @PostConstruct
    public void init() {
        log.info("=== AudioConfig 初始化 ===");
        log.info("Base dir: {}", baseDir);
        log.info("Archive dir: {}", archiveDir);
        log.info("Device-User Map size: {}", deviceUserMap != null ? deviceUserMap.size() : 0);
        if (deviceUserMap != null && !deviceUserMap.isEmpty()) {
            deviceUserMap.forEach((key, value) -> {
                log.info("  设备映射: {} -> {} ({})", key, 
                    value != null ? value.getUserName() : "null",
                    value != null ? value.getEmail() : "null");
            });
        }
        if (restClient == null) {
            restClient = new RestClient(10000, false);
        }
    }
    
    /**
     * 通过设备ID (did) 获取用户信息
     * 优先从配置文件中获取，如果配置文件中没有，则通过API获取
     * 
     * @param did 设备ID
     * @return UserInfo 用户信息，如果获取失败则返回 null
     */
    public UserInfo getUserInfoByDid(String did) {
        if (did == null || did.trim().isEmpty()) {
            log.warn("getUserInfoByDid: did 为空");
            return null;
        }
        
        // 1. 优先从配置文件中获取
        if (deviceUserMap != null && deviceUserMap.containsKey(did)) {
            UserInfo userInfo = deviceUserMap.get(did);
            log.debug("从配置文件中获取到用户信息: did={}, uid={}", did, userInfo != null ? userInfo.getUid() : null);
            return userInfo;
        }
        
        // 2. 检查缓存
        CacheEntry cacheEntry = apiUserInfoCache.get(did);
        if (cacheEntry != null) {
            if (cacheEntry.isExpired()) {
                // 缓存已过期，移除
                apiUserInfoCache.remove(did);
                log.debug("缓存已过期，移除: did={}", did);
            } else {
                // 缓存有效，直接返回
                UserInfo cachedUserInfo = cacheEntry.getUserInfo();
                log.debug("从缓存中获取到用户信息: did={}, uid={}", did, cachedUserInfo != null ? cachedUserInfo.getUid() : null);
                return cachedUserInfo;
            }
        }
        
        // 3. 如果配置文件和缓存中都没有，则通过API获取
        log.info("配置文件和缓存中未找到设备映射，通过API获取: did={}", did);
        try {
            String url = deviceInfoApiUrl + "/" + did;
            Map<String, String> headers = new HashMap<>();
            headers.put("X-Server-Token", serverToken);
            headers.put("X-Midun-Idc-Token", midunIdcToken);
            headers.put("Content-Type", "application/json");
            
            String response = restClient.get(url, headers);
            log.debug("设备信息API响应: did={}, response={}", did, response);
            
            if (response != null && !response.trim().isEmpty()) {
                DeviceInfoResponse deviceInfo = JsonUtils.toObject(response, DeviceInfoResponse.class);
                if (deviceInfo != null && deviceInfo.getUid() != null) {
                    // 将API返回的数据转换为UserInfo
                    // 注意：API只返回uid，其他字段需要从其他地方获取或设为默认值
                    UserInfo userInfo = new UserInfo();
                    userInfo.setUid(deviceInfo.getUid());
                    userInfo.setMid(deviceInfo.getUid()); // 使用uid作为mid
                    userInfo.setEmail(""); // API未返回email
                    userInfo.setUserName(""); // API未返回userName
                    
                    // 缓存结果，有效期6小时
                    long expireTime = System.currentTimeMillis() + CACHE_EXPIRE_TIME_MS;
                    apiUserInfoCache.put(did, new CacheEntry(userInfo, expireTime));
                    log.info("通过API获取到用户信息并缓存: did={}, uid={}, expireTime={}", 
                        did, deviceInfo.getUid(), expireTime);
                    return userInfo;
                } else {
                    log.warn("API返回的数据解析失败或uid为空: did={}, response={}", did, response);
                }
            } else {
                log.warn("API返回的响应为空: did={}", did);
            }
        } catch (Exception e) {
            log.error("通过API获取设备信息失败: did={}", did, e);
        }
        
        return null;
    }
    
    /**
     * 通过用户ID (uid) 获取设备ID列表
     * 优先从配置文件中获取，如果配置文件中没有，则通过API获取
     * 
     * @param uid 用户ID
     * @return 设备ID列表，如果获取失败则返回空列表
     */
    public List<String> getDeviceIdsByUid(String uid) {
        if (uid == null || uid.trim().isEmpty()) {
            log.warn("getDeviceIdsByUid: uid 为空");
            return new ArrayList<>();
        }
        
        // 1. 优先从配置文件中获取
        if (deviceUserMap != null && !deviceUserMap.isEmpty()) {
            List<String> deviceIds = deviceUserMap.entrySet().stream()
                    .filter(e -> uid.equals(e.getValue().getUid()))
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toList());
            if (!deviceIds.isEmpty()) {
                log.debug("从配置文件中获取到设备列表: uid={}, deviceIds={}", uid, deviceIds);
                return deviceIds;
            }
        }
        
        // 2. 检查缓存
        DeviceListCacheEntry cacheEntry = apiDeviceListCache.get(uid);
        if (cacheEntry != null) {
            if (cacheEntry.isExpired()) {
                // 缓存已过期，移除
                apiDeviceListCache.remove(uid);
                log.debug("设备列表缓存已过期，移除: uid={}", uid);
            } else {
                // 缓存有效，直接返回
                List<String> cachedDeviceIds = cacheEntry.getDeviceIds();
                log.debug("从缓存中获取到设备列表: uid={}, deviceIds={}", uid, cachedDeviceIds);
                return new ArrayList<>(cachedDeviceIds);
            }
        }
        
        // 3. 如果配置文件和缓存中都没有，则通过API获取
        log.info("配置文件和缓存中未找到设备列表，通过API获取: uid={}", uid);
        try {
            String url = deviceListApiUrl + "/" + uid;
            Map<String, String> headers = new HashMap<>();
            headers.put("X-Server-Token", serverToken);
            headers.put("X-Midun-Idc-Token", midunIdcToken);
            headers.put("Content-Type", "application/json");
            
            String response = restClient.get(url, headers);
            log.debug("设备列表API响应: uid={}, response={}", uid, response);
            
            if (response != null && !response.trim().isEmpty()) {
                // 解析API返回的JSON对象，格式: {"devices":[{"did":"...","uid":"...",...}]}
                Map<String, Object> responseMap = JsonUtils.toMap(response);
                if (responseMap != null && responseMap.containsKey("devices")) {
                    Object devicesObj = responseMap.get("devices");
                    if (devicesObj instanceof List) {
                        // 将 devices 数组转换为 List<DeviceInfoResponse>
                        // 先将 List 转换为 JSON 字符串，再解析为 List<DeviceInfoResponse>
                        String devicesJson = JsonUtils.toJsonString(devicesObj);
                        List<DeviceInfoResponse> deviceList = JsonUtils.toList(devicesJson, DeviceInfoResponse.class);
                        
                        if (deviceList != null && !deviceList.isEmpty()) {
                            // 提取设备ID列表
                            List<String> deviceIds = deviceList.stream()
                                    .map(DeviceInfoResponse::getDid)
                                    .filter(did -> did != null && !did.trim().isEmpty())
                                    .collect(Collectors.toList());
                            
                            // 缓存结果，有效期6小时
                            long expireTime = System.currentTimeMillis() + CACHE_EXPIRE_TIME_MS;
                            apiDeviceListCache.put(uid, new DeviceListCacheEntry(deviceIds, expireTime));
                            log.info("通过API获取到设备列表并缓存: uid={}, deviceIds={}, expireTime={}", 
                                uid, deviceIds, expireTime);
                            return deviceIds;
                        } else {
                            log.warn("API返回的devices数组为空: uid={}, response={}", uid, response);
                        }
                    } else {
                        log.warn("API返回的devices字段不是数组类型: uid={}, devices类型={}", uid, 
                            devicesObj != null ? devicesObj.getClass().getName() : "null");
                    }
                } else {
                    log.warn("API返回的JSON中未找到devices字段: uid={}, response={}", uid, response);
                }
            } else {
                log.warn("API返回的响应为空: uid={}", uid);
            }
        } catch (Exception e) {
            log.error("通过API获取设备列表失败: uid={}", uid, e);
        }
        
        return new ArrayList<>();
    }
}
