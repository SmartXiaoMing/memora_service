package com.voicethink.api.service.transcript;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 LLM 响应中提取 JSON（移植自 meeting_summary gemini_long_audio.extract_json_from_response）
 */
public final class JsonExtractUtil {

    private static final Pattern CODE_BLOCK = Pattern.compile("```(?:json)?\\s*\\n?(.*?)\\n?```", Pattern.DOTALL);

    private JsonExtractUtil() {
    }

    public static String extractJsonFromResponse(String text) {
        if (text == null) {
            return "{}";
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return trimmed;
        }

        Matcher matcher = CODE_BLOCK.matcher(trimmed);
        if (matcher.find()) {
            String extracted = matcher.group(1).trim();
            if (extracted.startsWith("{") || extracted.startsWith("[")) {
                return extracted;
            }
        }

        int startBrace = trimmed.indexOf('{');
        int endBrace = trimmed.lastIndexOf('}');
        if (startBrace != -1 && endBrace > startBrace) {
            return trimmed.substring(startBrace, endBrace + 1);
        }

        int startBracket = trimmed.indexOf('[');
        int endBracket = trimmed.lastIndexOf(']');
        if (startBracket != -1 && endBracket > startBracket) {
            return trimmed.substring(startBracket, endBracket + 1);
        }

        return trimmed;
    }
}
