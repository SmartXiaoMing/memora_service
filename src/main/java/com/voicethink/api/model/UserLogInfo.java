package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户日志信息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserLogInfo {

    /**
     * 是否存在日志
     */
    private Boolean exists;

    /**
     * 合并文件名称
     */
    private String fileName;

    /**
     * 文件大小(字节)
     */
    private Long fileSize;

    /**
     * 文件大小(可读格式)
     */
    private String fileSizeReadable;

    /**
     * 最后更新时间
     */
    private LocalDateTime lastModified;

    /**
     * 预览内容
     */
    private List<String> previewLines;
}
