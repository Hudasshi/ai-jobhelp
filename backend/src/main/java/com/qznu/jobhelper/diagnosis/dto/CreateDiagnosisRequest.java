package com.qznu.jobhelper.diagnosis.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 发起简历诊断请求。
 *
 * <p>JD 长度限制是接口契约的一部分：太短无法做有效匹配，太长会让单次 AI 上下文
 * 不可控。deliveryId 是可选的关联入口，不用于决定数据归属。</p>
 *
 * @param resumeId   要冻结并诊断的简历版本主键，必须属于当前用户
 * @param jd         目标岗位 JD，50～8000 字
 * @param deliveryId 可选关联投递；只用于补充岗位上下文，不能越权读取他人记录
 */
public record CreateDiagnosisRequest(
        @NotNull(message = "简历版本不能为空")
        Long resumeId,

        @NotBlank(message = "JD不能为空")
        @Size(min = 50, max = 8000, message = "JD长度必须为50至8000字")
        String jd,

        Long deliveryId
) {
}
