package com.voicethink.api.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 通用API响应模型
 * 
 * @param <T> 数据类型
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiResponse<T> {
    
    private int code;
    private String msg;
    private T data;
    private long ts;
    
    public ApiResponse() {
        this.ts = System.currentTimeMillis();
    }
    
    public ApiResponse(int code, String msg) {
        this();
        this.code = code;
        this.msg = msg;
    }
    
    public ApiResponse(int code, String msg, T data) {
        this(code, msg);
        this.data = data;
    }
    
    // 成功响应
    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(200, "操作成功", data);
    }
    
    public static <T> ApiResponse<T> success(String message, T data) {
        return new ApiResponse<>(200, message, data);
    }
    
    public static <T> ApiResponse<T> success() {
        return new ApiResponse<>(200, "操作成功");
    }
    
    // 失败响应
    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message);
    }
    
    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(500, message);
    }
    
    // Getters and Setters
    public int getCode() {
        return code;
    }
    
    public void setCode(int code) {
        this.code = code;
    }
    
    public String getMsg() {
        return msg;
    }
    
    public void setMsg(String msg) {
        this.msg = msg;
    }
    
    public T getData() {
        return data;
    }
    
    public void setData(T data) {
        this.data = data;
    }
    
    public long getTs() {
        return ts;
    }
    
    public void setTs(long ts) {
        this.ts = ts;
    }
}
