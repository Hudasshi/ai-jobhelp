package com.qznu.jobhelper.support.log.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 系统审计日志，只记录动作元数据，不记录密码、Token 和业务正文。
 */
@Getter
@Setter
@TableName("system_log")
public class SystemLog {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 操作用户 ID，系统任务可为空。 */
    private Long userId;
    /** 用户名快照。 */
    private String username;
    /** 冻结的九类审计动作之一。 */
    private String action;
    /** 1 成功，0 失败。 */
    private Integer success;
    /** 客户端 IP，仅用于审计。 */
    private String ip;
    /** 脱敏摘要，不写密码、Token 或业务正文。 */
    private String remark;
    /** 记录时间。 */
    private LocalDateTime createdAt;
}
