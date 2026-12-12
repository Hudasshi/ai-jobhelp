package com.qznu.jobhelper.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * AI 调用元数据日志。
 *
 * <p>严禁写入 Prompt、回答正文、文件内容或密钥，管理端只展示统计字段。</p>
 */
@Getter
@Setter
@TableName("ai_call_log")
public class AiCallLog {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 调用用户；注销后可为空。 */
    private Long userId;
    /** AI 场景：resume_parse/diagnose/jd_parse 等。 */
    private String scene;
    /** 实际使用的模型名。 */
    private String model;
    /** 估算输入 token。 */
    private Integer promptTokens;
    /** 估算输出 token。 */
    private Integer completionTokens;
    /** 调用耗时毫秒。 */
    private Integer durationMs;
    /** success/fail。 */
    private String status;
    /** 是否降级为本地结果：1 是，0 否。 */
    private Integer degraded;
    /** 估算成本。 */
    private BigDecimal costEstimate;
    /** 配额幂等操作 ID。 */
    private String operationId;
    /** 扣费自然日。 */
    private LocalDate quotaDate;
    /** 扣费代次。 */
    private Long quotaGeneration;
    /** 配额结算状态镜像。 */
    private String quotaState;
    /** 调用时间。 */
    private LocalDateTime createdAt;
}
