package com.voicethink.api.service.transcript;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JsonExtractUtilTest {

    @Test
    void extractPureJson() {
        assertEquals("{\"a\":1}", JsonExtractUtil.extractJsonFromResponse("{\"a\":1}"));
    }

    @Test
    void extractMarkdownBlock() {
        String input = "说明文字\n```json\n{\"transcript\":[]}\n```\n";
        assertTrue(JsonExtractUtil.extractJsonFromResponse(input).contains("transcript"));
    }

    @Test
    void extractEmbeddedJson() {
        String input = "结果如下： {\"scene_id\":\"s1\",\"transcript\":[]} 完毕";
        String json = JsonExtractUtil.extractJsonFromResponse(input);
        assertTrue(json.startsWith("{"));
        assertTrue(json.contains("scene_id"));
    }
}
