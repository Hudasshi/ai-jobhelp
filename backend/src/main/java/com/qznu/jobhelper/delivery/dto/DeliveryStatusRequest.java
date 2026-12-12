package com.qznu.jobhelper.delivery.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 投递状态流转请求。
 *
 * <p>状态不是任意字符串：服务端会按固定状态机校验是否允许从当前状态
 * 进入目标状态，并在进入终态后禁止再次流转。</p>
 *
 * @param status 目标状态，例如 applied、exam、interview、offer、rejected
 */
public record DeliveryStatusRequest(
        @NotBlank(message = "目标状态不能为空")
        String status
) {
}
