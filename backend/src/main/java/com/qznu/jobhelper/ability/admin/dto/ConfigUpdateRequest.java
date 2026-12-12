package com.qznu.jobhelper.ability.admin.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 批量更新配置；13 个键允许提交任意非空子集，但不允许重复键。
 *
 * <p>服务端采用“先全量校验、再单事务写入”的顺序，避免前几项已落库、
 * 后续项才失败造成半更新状态。</p>
 *
 * @param items 配置项集合，单次最多 13 项
 */
public record ConfigUpdateRequest(
        @NotEmpty(message = "配置项不能为空")
        @Size(max = 13, message = "配置项不能超过13个")
        List<@Valid ConfigItem> items
) {
}
