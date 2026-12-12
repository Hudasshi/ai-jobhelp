package com.qznu.jobhelper.ability.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * 能力条目新增/编辑请求。
 *
 * <p>detail 使用 Map 保留六类条目的差异化字段；具体键由前端 field-spec 驱动。</p>
 *
 * @param id        编辑时必填的条目主键；新增时必须为 null
 * @param entryType 六类条目之一，服务端会再次与字段契约校验
 * @param title     展示在能力库和简历中的条目标题
 * @param detail    与 entryType 对应的明细字段键值对
 * @param sortOrder 同类条目的人工排序值，越小越靠前
 */
public record AbilityRequest(
        Long id,
        @NotBlank(message = "条目类型不能为空") String entryType,
        @NotBlank(message = "标题不能为空")
        @Size(max = 500, message = "标题不能超过500个字符") String title,
        @NotNull(message = "明细不能为空") Map<String, Object> detail,
        Integer sortOrder
) {
}
