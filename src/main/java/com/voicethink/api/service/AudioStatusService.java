package com.voicethink.api.service;

import com.voicethink.api.config.AudioConfig;
import com.voicethink.api.model.AudioFileInfo;
import com.voicethink.api.model.DailyStat;
import com.voicethink.api.model.DailyUploadStats;
import com.voicethink.api.model.UserAudioStatus;
import com.voicethink.api.model.UserInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 录音状态服务
 */
@Slf4j
@Service
public class AudioStatusService {

    @Autowired
    private AudioConfig audioConfig;

    @Autowired
    private UserLogService userLogService;

    private static final int DEFAULT_MAX_FILES = 200;

    // 简单缓存：每60秒刷新一次上周统计
    private volatile List<DailyUploadStats> cachedWeeklyStats;
    private volatile long cachedWeeklyStatsAtMillis = 0L;
    private static final long WEEKLY_STATS_TTL_MILLIS = 60_000L;

    /**
     * 获取所有用户的录音状态
     */
    public List<UserAudioStatus> getAllUsersAudioStatus() {
        long startTime = System.currentTimeMillis();
        log.info("开始获取所有用户录音状态");

        List<UserAudioStatus> statusList = new ArrayList<>();

        String audioUploadPath = audioConfig.getBaseDir();

        // 获取audio目录下的所有设备目录
        long listStartTime = System.currentTimeMillis();
        File audioDir = new File(audioUploadPath);
        if (!audioDir.exists() || !audioDir.isDirectory()) {
            log.warn("音频上传目录不存在: {}", audioUploadPath);
            return statusList;
        }

        File[] deviceDirs = audioDir.listFiles(File::isDirectory);
        long listEndTime = System.currentTimeMillis();
        log.info("列出设备目录耗时: {}ms, 找到 {} 个设备", (listEndTime - listStartTime),
                deviceDirs != null ? deviceDirs.length : 0);

        if (deviceDirs == null || deviceDirs.length == 0) {
            log.info("没有找到设备目录");
            return statusList;
        }

        // 并行处理每个设备，显著降低总体耗时
        long parallelStartTime = System.currentTimeMillis();
        statusList = Arrays.stream(deviceDirs)
                .parallel()
                .map(dir -> {
                    long deviceStartTime = System.currentTimeMillis();
                    try {
                        UserAudioStatus status = getDeviceAudioStatus(dir.getName());
                        long deviceEndTime = System.currentTimeMillis();
                        log.info("设备 {} 处理耗时: {}ms, 文件数: {}",
                                dir.getName(),
                                (deviceEndTime - deviceStartTime),
                                status.getTotalCount());
                        return status;
                    } catch (Exception e) {
                        long deviceEndTime = System.currentTimeMillis();
                        log.warn("获取设备状态失败: {}, 耗时: {}ms", dir.getName(),
                                (deviceEndTime - deviceStartTime), e);
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        long parallelEndTime = System.currentTimeMillis();
        log.info("并行处理所有设备总耗时: {}ms", (parallelEndTime - parallelStartTime));

        // 按用户名排序
        long sortStartTime = System.currentTimeMillis();
        statusList.sort(Comparator.comparing(s -> s.getUserName() != null ? s.getUserName() : s.getDeviceId()));
        long sortEndTime = System.currentTimeMillis();
        log.info("排序耗时: {}ms", (sortEndTime - sortStartTime));

        long totalTime = System.currentTimeMillis() - startTime;
        log.info("获取所有用户录音状态完成，总耗时: {}ms, 返回 {} 个用户", totalTime, statusList.size());

        return statusList;
    }

    public List<DailyUploadStats> getLastWeekDailyStatsCached() {
        long cacheStartTime = System.currentTimeMillis();
        long now = System.currentTimeMillis();
        List<DailyUploadStats> snapshot = cachedWeeklyStats;
        if (snapshot != null && (now - cachedWeeklyStatsAtMillis) < WEEKLY_STATS_TTL_MILLIS) {
            log.info("getLastWeekDailyStatsCached 使用缓存，耗时: {}ms", System.currentTimeMillis() - cacheStartTime);
            return snapshot;
        }
        synchronized (this) {
            // 双检，避免重复计算
            if (cachedWeeklyStats != null
                    && (System.currentTimeMillis() - cachedWeeklyStatsAtMillis) < WEEKLY_STATS_TTL_MILLIS) {
                log.info("getLastWeekDailyStatsCached 使用缓存(双检后)，耗时: {}ms", System.currentTimeMillis() - cacheStartTime);
                return cachedWeeklyStats;
            }
            log.info("getLastWeekDailyStatsCached 缓存失效，开始重新计算");
            long calcStartTime = System.currentTimeMillis();
            List<DailyUploadStats> fresh = getLastWeekDailyStats();
            long calcEndTime = System.currentTimeMillis();
            log.info("getLastWeekDailyStats 计算耗时: {}ms", (calcEndTime - calcStartTime));
            cachedWeeklyStats = fresh;
            cachedWeeklyStatsAtMillis = System.currentTimeMillis();
            log.info("getLastWeekDailyStatsCached 总耗时: {}ms", System.currentTimeMillis() - cacheStartTime);
            return fresh;
        }
    }

    /**
     * 获取指定设备的录音状态
     */
    public UserAudioStatus getDeviceAudioStatus(String deviceId) {
        UserAudioStatus status = new UserAudioStatus();
        status.setDeviceId(deviceId);

        String audioUploadPath = audioConfig.getBaseDir();
        String audioArchivePath = audioConfig.getArchiveDir();
        Map<String, UserInfo> deviceUserMap = audioConfig.getDeviceUserMap();

        log.debug("设备ID: {}, deviceUserMap大小: {}", deviceId, deviceUserMap != null ? deviceUserMap.size() : 0);

        // 从device-user-map获取用户信息
        UserInfo userInfo = deviceUserMap != null ? deviceUserMap.get(deviceId) : null;
        if (userInfo != null) {
            status.setUserId(userInfo.getUid());
            status.setUserName(userInfo.getUserName());
            status.setEmail(userInfo.getEmail());
            log.debug("找到用户映射: {} -> {}", deviceId, userInfo.getUserName());
        } else {
            // 如果没有映射,使用设备ID作为用户ID
            status.setUserId(deviceId);
            status.setUserName(deviceId);
            log.debug("设备 {} 没有找到用户映射信息,deviceUserMap keys: {}",
                    deviceId, deviceUserMap != null ? deviceUserMap.keySet() : "null");
        }

        List<AudioFileInfo> audioFiles = new ArrayList<>();

        // 扫描upload目录
        long uploadScanStartTime = System.currentTimeMillis();
        File uploadDir = new File(audioUploadPath, deviceId);
        Map<String, AudioFileInfo> uploadedFiles = new HashMap<>();

        if (uploadDir.exists() && uploadDir.isDirectory()) {
            File[] files = uploadDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav") ||
                    name.toLowerCase().endsWith(".mp3") ||
                    name.toLowerCase().endsWith(".m4a") ||
                    name.toLowerCase().endsWith(".ogg") ||
                    name.toLowerCase().endsWith(".flac"));

            long listFilesTime = System.currentTimeMillis();
            log.debug("设备 {} 列出upload文件耗时: {}ms, 找到 {} 个文件",
                    deviceId, (listFilesTime - uploadScanStartTime), files != null ? files.length : 0);

            if (files != null) {
                long processUploadStartTime = System.currentTimeMillis();
                for (File file : files) {
                    AudioFileInfo info = createAudioFileInfo(file, false);
                    uploadedFiles.put(file.getName(), info);
                    audioFiles.add(info);
                }
                long processUploadEndTime = System.currentTimeMillis();
                log.debug("设备 {} 处理upload文件耗时: {}ms, 处理了 {} 个文件",
                        deviceId, (processUploadEndTime - processUploadStartTime), files.length);
            }
        }
        long uploadScanEndTime = System.currentTimeMillis();
        log.debug("设备 {} 扫描upload目录总耗时: {}ms", deviceId, (uploadScanEndTime - uploadScanStartTime));

        // 扫描archive目录
        long archiveScanStartTime = System.currentTimeMillis();
        File archiveDir = new File(audioArchivePath, deviceId);
        if (archiveDir.exists() && archiveDir.isDirectory()) {
            File[] files = archiveDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav") ||
                    name.toLowerCase().endsWith(".mp3") ||
                    name.toLowerCase().endsWith(".m4a") ||
                    name.toLowerCase().endsWith(".ogg") ||
                    name.toLowerCase().endsWith(".flac"));

            long listArchiveFilesTime = System.currentTimeMillis();
            log.debug("设备 {} 列出archive文件耗时: {}ms, 找到 {} 个文件",
                    deviceId, (listArchiveFilesTime - archiveScanStartTime), files != null ? files.length : 0);

            if (files != null) {
                long processArchiveStartTime = System.currentTimeMillis();
                for (File file : files) {
                    String fileName = file.getName();
                    if (uploadedFiles.containsKey(fileName)) {
                        // 文件已在upload目录中，标记为已归档
                        AudioFileInfo info = uploadedFiles.get(fileName);
                        info.setArchived(true);
                        // 使用archive目录中文件的最后修改时间作为归档时间
                        FileTimeInfo archiveTimeInfo = getFileTimeInfo(file);
                        info.setArchiveTime(archiveTimeInfo.lastModifiedTime);
                    } else {
                        // 文件只在archive目录中
                        AudioFileInfo info = createAudioFileInfo(file, true);
                        audioFiles.add(info);
                    }
                }
                long processArchiveEndTime = System.currentTimeMillis();
                log.debug("设备 {} 处理archive文件耗时: {}ms, 处理了 {} 个文件",
                        deviceId, (processArchiveEndTime - processArchiveStartTime), files.length);
            }
        }
        long archiveScanEndTime = System.currentTimeMillis();
        log.debug("设备 {} 扫描archive目录总耗时: {}ms", deviceId, (archiveScanEndTime - archiveScanStartTime));

        // 统计信息（基于完整文件集合）
        int totalCount = audioFiles.size();
        int archivedCount = (int) audioFiles.stream().filter(AudioFileInfo::getArchived).count();
        int notArchivedCount = totalCount - archivedCount;
        long totalSize = audioFiles.stream().mapToLong(AudioFileInfo::getFileSize).sum();
        int totalRecordingDuration = audioFiles.stream()
                .mapToInt(file -> file.getRecordingDurationMinutes() != null ? file.getRecordingDurationMinutes() : 0)
                .sum();

        status.setTotalCount(totalCount);
        status.setUploadedCount(totalCount);
        status.setArchivedCount(archivedCount);
        status.setNotArchivedCount(notArchivedCount);
        status.setTotalSize(totalSize);
        status.setTotalSizeReadable(formatFileSize(totalSize));
        status.setTotalRecordingDurationMinutes(totalRecordingDuration);
        status.setTotalRecordingDurationReadable(formatDuration(totalRecordingDuration));

        // 按上传时间倒序排列，并限制返回的文件数量
        audioFiles.sort(Comparator.comparing(AudioFileInfo::getUploadTime).reversed());
        List<AudioFileInfo> limitedFiles = audioFiles.size() > DEFAULT_MAX_FILES
                ? new ArrayList<>(audioFiles.subList(0, DEFAULT_MAX_FILES))
                : audioFiles;
        status.setAudioFiles(limitedFiles);

        // 日志信息改为按需加载，初始不返回
        status.setLogInfo(null);

        return status;
    }

    /**
     * 创建音频文件信息
     */
    private AudioFileInfo createAudioFileInfo(File file, boolean archived) {
        AudioFileInfo info = new AudioFileInfo();
        info.setFileName(file.getName());
        info.setFileSize(file.length());
        info.setFileSizeReadable(formatFileSize(file.length()));

        // 使用文件的创建时间和修改时间
        FileTimeInfo timeInfo = getFileTimeInfo(file);
        info.setUploadTime(timeInfo.creationTime); // 上传时间使用创建时间
        info.setArchived(archived);
        if (archived) {
            info.setArchiveTime(timeInfo.lastModifiedTime); // 归档时间使用最后修改时间
        }

        // 计算录音时长：如果文件大于9MB，则统计为5分钟，否则不计入
        info.setRecordingDurationMinutes(calculateRecordingDuration(file.length()));

        return info;
    }

    /**
     * 文件时间信息
     */
    private static class FileTimeInfo {
        LocalDateTime creationTime;
        LocalDateTime lastModifiedTime;

        FileTimeInfo(LocalDateTime creationTime, LocalDateTime lastModifiedTime) {
            this.creationTime = creationTime;
            this.lastModifiedTime = lastModifiedTime;
        }
    }

    /**
     * 获取文件时间信息（创建时间和最后修改时间）
     */
    private FileTimeInfo getFileTimeInfo(File file) {
        try {
            Path path = Paths.get(file.getAbsolutePath());
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
            LocalDateTime creationTime = LocalDateTime.ofInstant(attrs.creationTime().toInstant(),
                    ZoneId.systemDefault());
            LocalDateTime lastModifiedTime = LocalDateTime.ofInstant(attrs.lastModifiedTime().toInstant(),
                    ZoneId.systemDefault());
            return new FileTimeInfo(creationTime, lastModifiedTime);
        } catch (IOException e) {
            log.error("获取文件时间失败: {}", file.getAbsolutePath(), e);
            LocalDateTime now = LocalDateTime.now();
            return new FileTimeInfo(now, now);
        }
    }

    /**
     * 计算录音时长
     * 如果文件大于9MB，则统计为5分钟，否则不计入
     */
    private Integer calculateRecordingDuration(long fileSizeBytes) {
        long thresholdBytes = 9L * 1024 * 1024; // 9 MB in bytes
        return fileSizeBytes > thresholdBytes ? 5 : 0;
    }

    /**
     * 格式化录音时长
     */
    private String formatDuration(int minutes) {
        if (minutes < 60) {
            return minutes + "分钟";
        } else {
            int hours = minutes / 60;
            int remainingMinutes = minutes % 60;
            if (remainingMinutes == 0) {
                return hours + "小时";
            } else {
                return hours + "小时" + remainingMinutes + "分钟";
            }
        }
    }

    /**
     * 格式化文件大小
     */
    private String formatFileSize(long size) {
        if (size < 1024) {
            return size + " B";
        } else if (size < 1024 * 1024) {
            return String.format("%.2f KB", size / 1024.0);
        } else if (size < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", size / (1024.0 * 1024));
        } else {
            return String.format("%.2f GB", size / (1024.0 * 1024 * 1024));
        }
    }

    /**
     * 从文件名解析录音开始时间
     * 支持三种文件名格式：
     * 1. YYYYMMDDHHMM + 可选后缀 + .扩展名（12位数字）
     * 例如：202410201420A.wav -> 2024年10月20日14点20分
     * 2. MMDDHHMM + 可选后缀 + .扩展名（8位数字）
     * 例如：10201420A.wav -> 根据月份智能判断年份
     * 3. MDDHHMM + 可选后缀 + .扩展名（7位数字）
     * 例如：9222037A.wav -> 根据月份智能判断年份
     * 
     * 对于没有年份的格式（7位和8位），年份判断逻辑：
     * - 如果文件名中的月份 > 当前月份，则年份 = 当前年份 - 1（去年）
     * - 如果文件名中的月份 <= 当前月份，则年份 = 当前年份（今年）
     * 
     * @param fileName 文件名
     * @return 录音开始时间，如果解析失败返回null
     */
    private LocalDateTime parseRecordingStartTimeFromFileName(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return null;
        }

        int currentYear = LocalDate.now().getYear();
        int currentMonth = LocalDate.now().getMonthValue();

        // 先尝试匹配格式：YYYYMMDDHHMM + 可选后缀 + .扩展名（12位数字）
        // 例如：202410201420A.wav -> 2024年10月20日14点20分
        java.util.regex.Pattern pattern12 = java.util.regex.Pattern
                .compile("^(\\d{4})(\\d{2})(\\d{2})(\\d{2})(\\d{2})([A-Z]?)\\..*$");
        java.util.regex.Matcher matcher12 = pattern12.matcher(fileName);

        if (matcher12.matches()) {
            try {
                int year = Integer.parseInt(matcher12.group(1));
                int month = Integer.parseInt(matcher12.group(2));
                int day = Integer.parseInt(matcher12.group(3));
                int hour = Integer.parseInt(matcher12.group(4));
                int minute = Integer.parseInt(matcher12.group(5));

                // 验证时间有效性
                if (year < 2000 || year > 2100 || month < 1 || month > 12 || 
                        day < 1 || day > 31 || hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                    return null;
                }

                // 创建LocalDateTime，如果日期无效会抛出异常
                return LocalDateTime.of(year, month, day, hour, minute);
            } catch (Exception e) {
                log.debug("解析文件名录音开始时间失败: {}", fileName, e);
                return null;
            }
        }

        // 如果12位格式不匹配，尝试匹配格式：MMDDHHMM + 可选后缀 + .扩展名（8位数字）
        // 例如：10201420A.wav -> 10月20日14点20分
        java.util.regex.Pattern pattern8 = java.util.regex.Pattern
                .compile("^(\\d{2})(\\d{2})(\\d{2})(\\d{2})([A-Z]?)\\..*$");
        java.util.regex.Matcher matcher8 = pattern8.matcher(fileName);

        if (matcher8.matches()) {
            try {
                int month = Integer.parseInt(matcher8.group(1));
                int day = Integer.parseInt(matcher8.group(2));
                int hour = Integer.parseInt(matcher8.group(3));
                int minute = Integer.parseInt(matcher8.group(4));

                // 验证时间有效性
                if (month < 1 || month > 12 || day < 1 || day > 31 ||
                        hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                    return null;
                }

                // 智能判断年份：如果文件名中的月份 > 当前月份，则年份取去年；否则取今年
                int year = (month > currentMonth) ? (currentYear - 1) : currentYear;

                // 创建LocalDateTime，如果日期无效会抛出异常
                return LocalDateTime.of(year, month, day, hour, minute);
            } catch (Exception e) {
                log.debug("解析文件名录音开始时间失败: {}", fileName, e);
                return null;
            }
        }

        // 如果8位格式不匹配，尝试匹配格式：MDDHHMM + 可选后缀 + .扩展名（7位数字）
        // 例如：9222037A.wav -> 9月22日20点37分
        java.util.regex.Pattern pattern7 = java.util.regex.Pattern
                .compile("^(\\d{1})(\\d{2})(\\d{2})(\\d{2})([A-Z]?)\\..*$");
        java.util.regex.Matcher matcher7 = pattern7.matcher(fileName);

        if (matcher7.matches()) {
            try {
                int month = Integer.parseInt(matcher7.group(1));
                int day = Integer.parseInt(matcher7.group(2));
                int hour = Integer.parseInt(matcher7.group(3));
                int minute = Integer.parseInt(matcher7.group(4));

                // 验证时间有效性
                if (month < 1 || month > 12 || day < 1 || day > 31 ||
                        hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                    return null;
                }

                // 智能判断年份：如果文件名中的月份 > 当前月份，则年份取去年；否则取今年
                int year = (month > currentMonth) ? (currentYear - 1) : currentYear;

                // 创建LocalDateTime，如果日期无效会抛出异常
                return LocalDateTime.of(year, month, day, hour, minute);
            } catch (Exception e) {
                log.debug("解析文件名录音开始时间失败: {}", fileName, e);
                return null;
            }
        }

        return null;
    }

    /**
     * 获取过去7天的每日上传统计（按用户分组），不包含今天
     * 使用录音开始时间（从文件名解析）进行统计，而不是文件上传时间
     */
    public List<DailyUploadStats> getLastWeekDailyStats() {
        long methodStartTime = System.currentTimeMillis();
        log.info("开始计算过去7天每日上传统计");

        // 计算日期范围：过去7天（不含今天） => [yesterday-6, yesterday]
        LocalDate today = LocalDate.now();
        LocalDate endDate = today.minusDays(1); // yesterday
        LocalDate startDate = endDate.minusDays(6);

        // 按用户存储统计数据：userId -> (date -> DailyStat)
        Map<String, Map<LocalDate, DailyStat>> userStatsMap = new LinkedHashMap<>();
        Map<String, UserInfo> userInfoMap = new HashMap<>(); // userId -> UserInfo
        Map<String, String> deviceToUserIdMap = new HashMap<>(); // deviceId -> userId

        String audioUploadPath = audioConfig.getBaseDir();
        Map<String, UserInfo> deviceUserMap = audioConfig.getDeviceUserMap();

        long listDirsStartTime = System.currentTimeMillis();
        File audioDir = new File(audioUploadPath);
        if (!audioDir.exists() || !audioDir.isDirectory()) {
            log.warn("音频上传目录不存在: {}", audioUploadPath);
            return new ArrayList<>();
        }

        // 扫描所有设备目录
        File[] deviceDirs = audioDir.listFiles(File::isDirectory);
        long listDirsEndTime = System.currentTimeMillis();
        log.info("列出设备目录耗时: {}ms, 找到 {} 个设备",
                (listDirsEndTime - listDirsStartTime),
                deviceDirs != null ? deviceDirs.length : 0);

        if (deviceDirs == null || deviceDirs.length == 0) {
            log.info("没有找到设备目录");
            return new ArrayList<>();
        }

        // 初始化用户信息和设备映射
        for (File deviceDir : deviceDirs) {
            String deviceId = deviceDir.getName();
            UserInfo userInfo = deviceUserMap != null ? deviceUserMap.get(deviceId) : null;
            String userId;
            if (userInfo != null) {
                userId = userInfo.getUid();
                userInfoMap.put(userId, userInfo);
            } else {
                userId = deviceId; // 如果没有映射，使用设备ID作为用户ID
                UserInfo defaultUserInfo = new UserInfo();
                defaultUserInfo.setUid(deviceId);
                defaultUserInfo.setUserName(deviceId);
                defaultUserInfo.setEmail("");
                userInfoMap.put(userId, defaultUserInfo);
            }
            deviceToUserIdMap.put(deviceId, userId);
        }

        // 初始化每个用户的每日统计（不含今天）
        for (String userId : userInfoMap.keySet()) {
            Map<LocalDate, DailyStat> dailyStatsMap = new LinkedHashMap<>();
            for (int i = 6; i >= 0; i--) {
                LocalDate date = endDate.minusDays(6 - i);
                DailyStat stat = new DailyStat();
                stat.setDate(date.format(DateTimeFormatter.ISO_LOCAL_DATE));
                stat.setDurationMinutes(0);
                stat.setDurationReadable(formatDuration(0));
                stat.setFileCount(0);
                dailyStatsMap.put(date, stat);
            }
            userStatsMap.put(userId, dailyStatsMap);
        }

        // 统计每个设备的文件
        long scanFilesStartTime = System.currentTimeMillis();
        int totalFilesScanned = 0;
        int totalFilesProcessed = 0;
        int totalFileTimeReads = 0;
        int deviceIndex = 0;

        log.info("开始扫描 {} 个设备的文件", deviceDirs.length);
        for (File deviceDir : deviceDirs) {
            deviceIndex++;
            long deviceStartTime = System.currentTimeMillis();
            String deviceId = deviceDir.getName();
            log.info("开始处理设备 {}/{}: {}", deviceIndex, deviceDirs.length, deviceId);

            String userId = deviceToUserIdMap.get(deviceId);
            if (userId == null) {
                log.debug("设备 {} 没有对应的userId，跳过", deviceId);
                continue;
            }
            Map<LocalDate, DailyStat> dailyStatsMap = userStatsMap.get(userId);
            if (dailyStatsMap == null) {
                log.debug("设备 {} 没有对应的dailyStatsMap，跳过", deviceId);
                continue;
            }

            // 扫描upload目录中的文件
            long listFilesStartTime = System.currentTimeMillis();
            log.info("设备 {} 开始列出upload文件，目录: {}", deviceId, deviceDir.getAbsolutePath());
            File[] files = deviceDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav") ||
                    name.toLowerCase().endsWith(".mp3") ||
                    name.toLowerCase().endsWith(".m4a") ||
                    name.toLowerCase().endsWith(".ogg") ||
                    name.toLowerCase().endsWith(".flac"));
            long listFilesEndTime = System.currentTimeMillis();
            long listFilesTime = listFilesEndTime - listFilesStartTime;
            totalFilesScanned += (files != null ? files.length : 0);
            log.info("设备 {} 列出upload文件耗时: {}ms, 找到 {} 个文件",
                    deviceId, listFilesTime, files != null ? files.length : 0);
            if (listFilesTime > 1000) {
                log.warn("设备 {} 列出upload文件耗时过长: {}ms", deviceId, listFilesTime);
            }

            // 构建upload文件名集合，用于快速检查archive文件是否已在upload目录中
            Set<String> uploadFileNames = new HashSet<>();
            if (files != null) {
                for (File file : files) {
                    uploadFileNames.add(file.getName());
                }
            }
            log.debug("设备 {} 构建upload文件名集合，包含 {} 个文件", deviceId, uploadFileNames.size());

            if (files != null) {
                long processFilesStartTime = System.currentTimeMillis();
                for (File file : files) {
                    try {
                        // 从文件名解析录音开始时间
                        LocalDateTime recordingStartTime = parseRecordingStartTimeFromFileName(file.getName());
                        LocalDate recordingDate = null;

                        if (recordingStartTime != null) {
                            recordingDate = recordingStartTime.toLocalDate();
                        } else {
                            // 如果无法从文件名解析，回退到使用文件创建时间
                            long fileTimeStart = System.currentTimeMillis();
                            FileTimeInfo timeInfo = getFileTimeInfo(file);
                            totalFileTimeReads++;
                            long fileTimeEnd = System.currentTimeMillis();
                            if (fileTimeEnd - fileTimeStart > 10) {
                                log.debug("读取文件属性耗时较长: {}ms, 文件: {}",
                                        (fileTimeEnd - fileTimeStart), file.getName());
                            }
                            recordingDate = timeInfo.creationTime.toLocalDate();
                            log.debug("无法从文件名解析录音开始时间，使用文件创建时间: {}", file.getName());
                        }

                        // 只统计过去7天（不含今天）的文件
                        if (recordingDate != null && !recordingDate.isBefore(startDate)
                                && !recordingDate.isAfter(endDate)) {
                            DailyStat stat = dailyStatsMap.get(recordingDate);
                            if (stat != null) {
                                // 累加时长和文件数
                                Integer duration = calculateRecordingDuration(file.length());
                                stat.setDurationMinutes(stat.getDurationMinutes() + duration);
                                stat.setFileCount(stat.getFileCount() + 1);
                            }
                        }
                        totalFilesProcessed++;
                    } catch (Exception e) {
                        log.warn("处理文件失败: {}", file.getAbsolutePath(), e);
                    }
                }
                long processFilesEndTime = System.currentTimeMillis();
                log.debug("设备 {} 处理upload文件耗时: {}ms, 处理了 {} 个文件",
                        deviceId, (processFilesEndTime - processFilesStartTime), files.length);
            }

            // 也扫描archive目录（但要避免重复计算）
            long archiveScanStartTime = System.currentTimeMillis();
            String audioArchivePath = audioConfig.getArchiveDir();
            File archiveDeviceDir = new File(audioArchivePath, deviceId);
            log.info("设备 {} 开始扫描archive目录: {}", deviceId, archiveDeviceDir.getAbsolutePath());

            long archiveExistsCheckStart = System.currentTimeMillis();
            boolean archiveExists = archiveDeviceDir.exists();
            boolean archiveIsDir = archiveDeviceDir.isDirectory();
            long archiveExistsCheckEnd = System.currentTimeMillis();
            log.info("设备 {} archive目录存在性检查耗时: {}ms, exists: {}, isDirectory: {}",
                    deviceId, (archiveExistsCheckEnd - archiveExistsCheckStart), archiveExists, archiveIsDir);

            if (archiveExists && archiveIsDir) {
                long listArchiveFilesStart = System.currentTimeMillis();
                File[] archiveFiles = archiveDeviceDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav") ||
                        name.toLowerCase().endsWith(".mp3") ||
                        name.toLowerCase().endsWith(".ogg") ||
                        name.toLowerCase().endsWith(".m4a") ||
                        name.toLowerCase().endsWith(".flac"));
                long listArchiveFilesEnd = System.currentTimeMillis();
                long listArchiveFilesTime = listArchiveFilesEnd - listArchiveFilesStart;
                log.info("设备 {} 列出archive文件耗时: {}ms, 找到 {} 个文件",
                        deviceId, listArchiveFilesTime, archiveFiles != null ? archiveFiles.length : 0);
                if (listArchiveFilesTime > 1000) {
                    log.warn("设备 {} 列出archive文件耗时过长: {}ms", deviceId, listArchiveFilesTime);
                }

                if (archiveFiles != null) {
                    long existsCheckTotalTime = 0;
                    int existsCheckCount = 0;
                    for (File file : archiveFiles) {
                        // 检查是否在upload目录中已经统计过（通过文件名判断）
                        // 使用Set查找替代File.exists()，性能提升显著
                        long existsCheckStart = System.currentTimeMillis();
                        boolean uploadFileExists = uploadFileNames.contains(file.getName());
                        long existsCheckEnd = System.currentTimeMillis();
                        existsCheckTotalTime += (existsCheckEnd - existsCheckStart);
                        existsCheckCount++;
                        if (uploadFileExists) {
                            // 文件在upload目录也存在，跳过以避免重复统计
                            continue;
                        }

                        try {
                            // 从文件名解析录音开始时间
                            LocalDateTime recordingStartTime = parseRecordingStartTimeFromFileName(file.getName());
                            LocalDate recordingDate = null;

                            if (recordingStartTime != null) {
                                recordingDate = recordingStartTime.toLocalDate();
                            } else {
                                // 如果无法从文件名解析，回退到使用文件创建时间
                                long fileTimeStart = System.currentTimeMillis();
                                FileTimeInfo timeInfo = getFileTimeInfo(file);
                                totalFileTimeReads++;
                                long fileTimeEnd = System.currentTimeMillis();
                                if (fileTimeEnd - fileTimeStart > 10) {
                                    log.debug("读取archive文件属性耗时较长: {}ms, 文件: {}",
                                            (fileTimeEnd - fileTimeStart), file.getName());
                                }
                                recordingDate = timeInfo.creationTime.toLocalDate();
                                log.debug("无法从文件名解析录音开始时间，使用文件创建时间: {}", file.getName());
                            }

                            // 只统计过去7天（不含今天）的文件
                            if (recordingDate != null && !recordingDate.isBefore(startDate)
                                    && !recordingDate.isAfter(endDate)) {
                                DailyStat stat = dailyStatsMap.get(recordingDate);
                                if (stat != null) {
                                    // 累加时长和文件数
                                    Integer duration = calculateRecordingDuration(file.length());
                                    stat.setDurationMinutes(stat.getDurationMinutes() + duration);
                                    stat.setFileCount(stat.getFileCount() + 1);
                                }
                            }
                        } catch (Exception e) {
                            log.warn("处理归档文件失败: {}", file.getAbsolutePath(), e);
                        }
                    }
                    if (existsCheckCount > 0) {
                        log.info("设备 {} archive文件exists检查总耗时: {}ms, 检查次数: {}, 平均: {}ms/次",
                                deviceId, existsCheckTotalTime, existsCheckCount,
                                existsCheckTotalTime / existsCheckCount);
                        if (existsCheckTotalTime > 1000) {
                            log.warn("设备 {} archive文件exists检查耗时过长: {}ms", deviceId, existsCheckTotalTime);
                        }
                    }
                }
            }
            long archiveScanEndTime = System.currentTimeMillis();
            long deviceTotalTime = System.currentTimeMillis() - deviceStartTime;
            log.info("设备 {} 统计完成，总耗时: {}ms (archive扫描: {}ms)",
                    deviceId, deviceTotalTime, (archiveScanEndTime - archiveScanStartTime));
        }

        long scanFilesEndTime = System.currentTimeMillis();
        log.info("文件扫描和处理完成，总耗时: {}ms, 扫描文件数: {}, 处理文件数: {}, 读取文件属性次数: {}",
                (scanFilesEndTime - scanFilesStartTime), totalFilesScanned, totalFilesProcessed, totalFileTimeReads);

        // 更新可读格式的时长并构建返回结果
        long buildResultStartTime = System.currentTimeMillis();
        List<DailyUploadStats> result = new ArrayList<>();
        for (Map.Entry<String, Map<LocalDate, DailyStat>> entry : userStatsMap.entrySet()) {
            String userId = entry.getKey();
            Map<LocalDate, DailyStat> dailyStatsMap = entry.getValue();
            UserInfo userInfo = userInfoMap.get(userId);

            // 更新可读格式的时长
            for (DailyStat stat : dailyStatsMap.values()) {
                stat.setDurationReadable(formatDuration(stat.getDurationMinutes()));
            }

            // 创建用户统计对象
            DailyUploadStats userStats = new DailyUploadStats();
            userStats.setUserId(userId);
            userStats.setUserName(userInfo != null ? userInfo.getUserName() : userId);
            userStats.setEmail(userInfo != null ? userInfo.getEmail() : "");

            // 找到该用户对应的设备ID（可能有多个设备，这里取第一个）
            String deviceId = null;
            for (Map.Entry<String, String> deviceEntry : deviceToUserIdMap.entrySet()) {
                if (deviceEntry.getValue().equals(userId)) {
                    deviceId = deviceEntry.getKey();
                    break;
                }
            }
            userStats.setDeviceId(deviceId);
            userStats.setDailyStats(new ArrayList<>(dailyStatsMap.values()));

            result.add(userStats);
        }

        // 按用户名排序
        long sortStartTime = System.currentTimeMillis();
        result.sort(Comparator.comparing(s -> s.getUserName() != null ? s.getUserName() : s.getUserId()));
        long sortEndTime = System.currentTimeMillis();
        log.info("排序耗时: {}ms", (sortEndTime - sortStartTime));

        long buildResultEndTime = System.currentTimeMillis();
        log.info("构建返回结果耗时: {}ms", (buildResultEndTime - buildResultStartTime));

        long totalTime = System.currentTimeMillis() - methodStartTime;
        log.info("getLastWeekDailyStats 完成，总耗时: {}ms, 返回 {} 个用户统计", totalTime, result.size());

        return result;
    }

    /**
     * 获取指定用户指定日期的录音时长（分钟）
     * 
     * @param userId 用户ID
     * @param date   日期
     * @return 录音时长（分钟），如果没有录音返回0
     */
    public Integer getUserDailyRecordingDuration(String userId, LocalDate date) {
        log.debug("获取用户 {} 在日期 {} 的录音时长", userId, date);

        String audioUploadPath = audioConfig.getBaseDir();
        String audioArchivePath = audioConfig.getArchiveDir();
        Map<String, UserInfo> deviceUserMap = audioConfig.getDeviceUserMap();

        // 找到用户对应的设备ID
        String deviceId = null;
        for (Map.Entry<String, UserInfo> entry : deviceUserMap.entrySet()) {
            if (entry.getValue().getUid().equals(userId)) {
                deviceId = entry.getKey();
                break;
            }
        }

        if (deviceId == null) {
            log.debug("用户 {} 没有找到对应的设备ID", userId);
            return 0;
        }

        int totalDuration = 0;

        // 扫描upload目录
        File uploadDir = new File(audioUploadPath, deviceId);
        Set<String> processedFileNames = new HashSet<>();

        if (uploadDir.exists() && uploadDir.isDirectory()) {
            File[] files = uploadDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav") ||
                    name.toLowerCase().endsWith(".mp3") ||
                    name.toLowerCase().endsWith(".m4a") ||
                    name.toLowerCase().endsWith(".ogg") ||
                    name.toLowerCase().endsWith(".flac"));

            if (files != null) {
                for (File file : files) {
                    processedFileNames.add(file.getName());
                    LocalDateTime recordingStartTime = parseRecordingStartTimeFromFileName(file.getName());
                    LocalDate recordingDate = null;

                    if (recordingStartTime != null) {
                        recordingDate = recordingStartTime.toLocalDate();
                    } else {
                        FileTimeInfo timeInfo = getFileTimeInfo(file);
                        recordingDate = timeInfo.creationTime.toLocalDate();
                    }

                    if (recordingDate != null && recordingDate.equals(date)) {
                        Integer duration = calculateRecordingDuration(file.length());
                        totalDuration += duration;
                    }
                }
            }
        }

        // 扫描archive目录（避免重复计算）
        File archiveDir = new File(audioArchivePath, deviceId);
        if (archiveDir.exists() && archiveDir.isDirectory()) {
            File[] files = archiveDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".wav") ||
                    name.toLowerCase().endsWith(".mp3") ||
                    name.toLowerCase().endsWith(".m4a") ||
                    name.toLowerCase().endsWith(".ogg") ||
                    name.toLowerCase().endsWith(".flac"));

            if (files != null) {
                for (File file : files) {
                    // 如果文件已在upload目录中处理过，跳过
                    if (processedFileNames.contains(file.getName())) {
                        continue;
                    }

                    LocalDateTime recordingStartTime = parseRecordingStartTimeFromFileName(file.getName());
                    LocalDate recordingDate = null;

                    if (recordingStartTime != null) {
                        recordingDate = recordingStartTime.toLocalDate();
                    } else {
                        FileTimeInfo timeInfo = getFileTimeInfo(file);
                        recordingDate = timeInfo.creationTime.toLocalDate();
                    }

                    if (recordingDate != null && recordingDate.equals(date)) {
                        Integer duration = calculateRecordingDuration(file.length());
                        totalDuration += duration;
                    }
                }
            }
        }

        log.debug("用户 {} 在日期 {} 的录音时长: {} 分钟", userId, date, totalDuration);
        return totalDuration;
    }
}
