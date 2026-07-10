package com.voicethink.api.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.type.CollectionType;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class JsonUtils {
    public static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY);

    public static String toJsonString(Object object) {
        return toJsonString(object, false);
    }

    public static String toJsonString(Object object, boolean pretty) {
        try {
            if (pretty) {
                return OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(object);
            } else {
                return OBJECT_MAPPER.writeValueAsString(object);
            }
        } catch (Throwable t) {
            throw wrapRuntimeException(t);
        }
    }

    public static <T> T toObject(String jsonStr, Class<T> clazz) {
        try {
            return OBJECT_MAPPER.readValue(jsonStr, clazz);
        } catch (Throwable t) {
            throw wrapRuntimeException(t);
        }
    }

    public static Map<String, Object> toMap(String jsonStr) {
        return OBJECT_MAPPER.convertValue(toJsonNode(jsonStr), new TypeReference<Map<String, Object>>(){});
    }

    public static JsonNode toJsonNode(String jsonStr) {
        try {
            return OBJECT_MAPPER.readTree(jsonStr);
        } catch (Throwable t) {
            throw wrapRuntimeException(t);
        }
    }

    public static <T> T toObject(Map<String, Object> map, Class<T> clazz) {
        return OBJECT_MAPPER.convertValue(map, clazz);
    }
    public static <T> List<T> toList(String jsonStr, Class<T> clazz) {
        try {
            JavaType javaType = OBJECT_MAPPER.getTypeFactory().constructParametricType(ArrayList.class, clazz);
            return OBJECT_MAPPER.readValue(jsonStr, javaType);
        } catch (Throwable t) {
            throw wrapRuntimeException(t);
        }
    }

    public static <T> List<T> toList(List<Object> list, Class<T> clazz) {
        CollectionType listType = OBJECT_MAPPER.getTypeFactory().constructCollectionType(ArrayList.class, clazz);
        return OBJECT_MAPPER.convertValue(list, listType);
    }

    public static boolean verifyJson(String jsonStr) {
        try {
            // 尝试解析JSON字符串
            OBJECT_MAPPER.readTree(jsonStr);
            // 如果成功解析，返回true
            return true;
        } catch (JsonProcessingException e) {
            // 如果JSON解析失败，捕获JsonProcessingException异常
            return false;
        } catch (IOException e) {
            // 如果发生IO错误，捕获IOException异常
            return false;
        }
    }

    static RuntimeException wrapRuntimeException(Throwable t) {
        return t instanceof  RuntimeException ? (RuntimeException) t : new RuntimeException(t);
    }


    public static void main(String[] args) {
        long N = 1000_000_000L;
        long t1 = System.currentTimeMillis();
        double d = 0;
        for (int i = 0; i < N; i++) {
            d = (i + 100001.01) / (i + 102.02);
        }
        long t2 = System.currentTimeMillis();
        System.out.println("cost1:" + (t2 - t1));
        t1 = System.currentTimeMillis();
        double a = 0;
        for (int i = 0; i < N; i++) {
            a = (i + 100001.01) * (i + 100002.02);
        }
        t2 = System.currentTimeMillis();
        System.out.println("cost0:" + (t2 - t1));
        float c = 0;
        for (int i = 0; i < N; i++) {
            c = (i + 100001.01f) * (i + 100002.02f);
        }
        t2 = System.currentTimeMillis();
        System.out.println("cost1:" + (t2 - t1));
        int b = 0;
        t1 = System.currentTimeMillis();
        for (int i = 0; i < N; i++) {
            b = (i + 100001) * (i + 100002);
        }
        t2 = System.currentTimeMillis();
        System.out.println("cost1:" + (t2 - t1));

        t1 = System.currentTimeMillis();
        for (int i = 0; i < N; i++) {
            b = ((i + 100001) >> 16) * ((i + 100002) >> 16);
        }
        t2 = System.currentTimeMillis();
        System.out.println("cost1:" + (t2 - t1));
        System.out.println("a = " + a + ", b = " + b + ", c=" + c + ", d=" + d + "");
    }
}
