package com.qznu.jobhelper.ability.admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 管理员覆盖目标用户每日配额；值是覆盖值，不是增量。
 *
 * <p>只修改每日上限，不会重置当天已用次数或配额代次，因此调整上限
 * 不能成为绕过当日使用量的手段。</p>
 *
 * @param override 新的每日配额上限，0 表示当天不能再发起新的 AI 调用
 */
public record QuotaOverrideRequest(
        @NotNull(message = "配额不能为空")
        @Min(value = 0, message = "配额不能小于0")
        @Max(value = 999, message = "配额不能大于999")
        Integer override
) {
}
