package com.qznu.jobhelper.delivery.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 同步解析 JD 的请求体。
 *
 * <p>该接口用于用户在新增投递前快速提取公司和技能信息；它不创建投递记录，
 * 解析失败时也不会影响已存在的投递数据。</p>
 *
 * @param jdRaw 原始岗位描述，长度限制 8000 字
 */
public record ParseJobDescriptionRequest(
        @NotBlank(message = "JD不能为空")
        @Size(max = 8000, message = "JD不能超过8000字")
        String jdRaw
) {
}
