package com.qznu.jobhelper.common.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * JSON 序列化辅助类。
 *
 * <p>数据库内的 JSON 文本统一通过 ObjectMapper 处理，避免手拼字符串导致转义错误。</p>
 */
@Component
public class JsonUtils {

    private final ObjectMapper objectMapper;

    /** 注入 Spring 已配置好的 ObjectMapper，复用日期格式等全局规则。 */
    public JsonUtils(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 将对象序列化为数据库中的 JSON 文本。序列化失败属于程序错误，
     * 直接抛出 IllegalStateException，避免写入半截 JSON。
     */
    public String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("JSON 序列化失败", exception);
        }
    }

    /**
     * 读取 JSON 数组。历史数据为空或格式损坏时返回空列表，
     * 让列表页面仍能展示其他正常数据。
     */
    public List<Map<String, Object>> readList(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            return Collections.emptyList();
        }
    }

    /**
     * 读取 JSON 对象。空值或损坏数据返回空 Map，调用方可继续使用 get 判断字段。
     */
    public Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            return Collections.emptyMap();
        }
    }

    /**
     * 按指定类型读取 JSON。该路径用于必须成功解析的业务数据，
     * 因此解析失败会抛异常而不是静默返回 null。
     */
    public <T> T read(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("JSON 反序列化失败", exception);
        }
    }
}
