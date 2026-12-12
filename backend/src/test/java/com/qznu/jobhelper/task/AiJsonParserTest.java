package com.qznu.jobhelper.task;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qznu.jobhelper.common.util.JsonUtils;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结构化 AI 输出的解析边界测试。
 */
class AiJsonParserTest {

    private final AiJsonParser parser = new AiJsonParser(new JsonUtils(new ObjectMapper()));

    @Test
    void readsObjectFromFencedJsonWithExplanation() {
        String raw = """
                下面是解析结果：
                ```json
                {"company":"示例公司","position":"Java 开发","skills":["Java"]}
                ```
                以上。
                """;

        Map<String, Object> value = parser.readObject(raw).orElseThrow();

        assertThat(value.get("company")).isEqualTo("示例公司");
        assertThat(value.get("position")).isEqualTo("Java 开发");
    }

    @Test
    void readsArrayFromPlainJson() {
        List<Map<String, Object>> value = parser.readArray(
                "[{\"no\":1,\"category\":\"深挖\",\"question\":\"介绍一下项目\"}]")
                .orElseThrow();

        assertThat(value).hasSize(1);
        assertThat(value.get(0).get("category")).isEqualTo("深挖");
    }

    @Test
    void invalidContentReturnsEmptyInsteadOfThrowing() {
        assertThat(parser.readObject("模型这次没有返回 JSON")).isEmpty();
        assertThat(parser.readArray("{\"not\":\"array\"}")).isEmpty();
        assertThat(parser.readObject(null)).isEmpty();
    }
}
