package com.qznu.jobhelper.task;

import com.qznu.jobhelper.common.util.JsonUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AI 结构化输出解析器。
 *
 * <p>大模型经常把 JSON 包在 Markdown 代码块中，或者前后附带解释文字。
 * 这里先提取最外层的 JSON 对象/数组，再用项目统一的 ObjectMapper 解析；
 * 解析失败返回空 Optional，由业务层回退到可解释的本地规则。</p>
 */
@Component
public class AiJsonParser {

    private final JsonUtils jsonUtils;

    public AiJsonParser(JsonUtils jsonUtils) {
        this.jsonUtils = jsonUtils;
    }

    /**
     * 解析一个 JSON 对象。允许模型在 JSON 前后附带说明文字。
     */
    public Optional<Map<String, Object>> readObject(String raw) {
        String json = extractJson(raw, '{', '}');
        if (json == null) {
            return Optional.empty();
        }
        Map<String, Object> value = jsonUtils.readMap(json);
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    /**
     * 解析 JSON 数组，并过滤掉非对象元素，保证业务层拿到统一 Map 列表。
     */
    public Optional<List<Map<String, Object>>> readArray(String raw) {
        String json = extractJson(raw, '[', ']');
        if (json == null) {
            return Optional.empty();
        }
        List<Map<String, Object>> value = jsonUtils.readList(json);
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    /**
     * 提取最外层 JSON。支持 ```json 代码块和前后说明文字。
     */
    public String extractJson(String raw, char open, char close) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim()
                .replaceFirst("(?s)^```(?:json)?\\s*", "")
                .replaceFirst("(?s)\\s*```$", "")
                .trim();

        int start = cleaned.indexOf(open);
        int end = cleaned.lastIndexOf(close);
        if (start < 0 || end <= start) {
            return null;
        }
        return cleaned.substring(start, end + 1);
    }
}
