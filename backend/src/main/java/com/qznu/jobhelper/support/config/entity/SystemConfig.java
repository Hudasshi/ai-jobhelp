package com.qznu.jobhelper.support.config.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 可热更新的系统配置。数据库值优先于 application.yml。
 */
@Getter
@Setter
@TableName("system_config")
public class SystemConfig {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 配置键，唯一。 */
    private String configKey;
    /** 配置值，统一按字符串存储，由 ConfigService 转换类型。 */
    private String configValue;
    /** 管理端展示说明和值域。 */
    private String remark;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
