package com.qznu.jobhelper.ability.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 单个系统配置项。
 *
 * <p>配置键必须落在服务端白名单内；这里只承载键值，合法范围、类型转换
 * 和事务写入由 {@code AdminService} 统一处理。</p>
 *
 * @param configKey   白名单中的配置键
 * @param configValue 待保存的文本值，服务端会按配置类型继续校验
 */
public record ConfigItem(
        @NotBlank(message = "配置键不能为空")
        String configKey,

        @NotBlank(message = "配置值不能为空")
        @Size(max = 500, message = "配置值不能超过500字")
        String configValue
) {
}
