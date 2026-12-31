package com.seekey.seekeyagenttoolkit.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.annotation.JsonInclude;

/** 统一的 JSON / YAML 映射器配置。 */
public final class Json {
    private static final ObjectMapper JSON = configure(new ObjectMapper());
    private static final ObjectMapper YAML = configure(new ObjectMapper(new YAMLFactory()));

    private Json() {
    }

    private static ObjectMapper configure(ObjectMapper mapper) {
        mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
        mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        return mapper;
    }

    public static ObjectMapper json() {
        return JSON;
    }

    public static ObjectMapper yaml() {
        return YAML;
    }

    public static String pretty(Object value) {
        try {
            return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value) + "\n";
        } catch (JsonProcessingException e) {
            throw new SatException(ExitCode.INTERNAL, "JSON_SERIALIZE", "无法序列化 JSON：" + e.getOriginalMessage());
        }
    }

    public static String compact(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new SatException(ExitCode.INTERNAL, "JSON_SERIALIZE", "无法序列化 JSON：" + e.getOriginalMessage());
        }
    }

    public static <T> T readJson(String content, Class<T> type, String source) {
        try {
            return JSON.readValue(content, type);
        } catch (JsonProcessingException e) {
            throw new SatException(ExitCode.CHECK_FAILED, "JSON_INVALID",
                    source + " 不是合法或符合结构的 JSON：" + e.getOriginalMessage());
        }
    }

    /** 生成可作为 YAML 双引号标量的文本（JSON 字符串同时也是合法 YAML 标量）。 */
    public static String quoteYaml(String value) {
        try {
            return JSON.writeValueAsString(value == null ? "" : value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
