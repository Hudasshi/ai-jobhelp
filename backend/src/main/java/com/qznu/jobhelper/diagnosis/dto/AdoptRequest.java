package com.qznu.jobhelper.diagnosis.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 切换某条诊断建议的采纳状态。
 *
 * <p>只更新当前诊断报告中的采纳标记，不会直接改写能力库或已经保存的简历快照。</p>
 *
 * @param adopted true 表示采纳，false 表示取消采纳
 */
public record AdoptRequest(
        @NotNull(message = "采纳状态不能为空")
        Boolean adopted
) {
}
