package com.qznu.jobhelper.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * AI 异步任务，同时兼具站内通知能力。
 */
@Getter
@Setter
@TableName("ai_task")
public class AiTask {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户。 */
    private Long userId;
    /** 任务类型：resume_parse/resume_generate/diagnose/interview_gen。 */
    private String taskType;
    /** 业务主键，含义由 taskType 决定。 */
    private Long bizId;
    /** QUEUED/RUNNING/SUCCESS/FAIL。 */
    private String status;
    /** 进度百分比。 */
    private Integer progress;
    /** 失败原因摘要。 */
    private String failReason;
    /** 成功结果的业务主键。 */
    private Long resultRef;
    /** 成功结果 JSON；大正文会在保留期后清理。 */
    private String resultJson;
    /** 提交时冻结的输入快照。 */
    private String inputSnapshot;
    /** 扣费时的自然日。 */
    private LocalDate quotaDate;
    /** 扣费时的配额代次。 */
    private Long quotaGeneration;
    /** 配额结算状态：charged/settled/refunded。 */
    private String quotaState;
    /** 是否已经退款：1 是，0 否。 */
    private Integer refunded;
    /** 通知是否已读：1 是，0 否。 */
    private Integer readFlag;
    /** 创建时间。 */
    private LocalDateTime createdAt;
    /** 开始执行时间。 */
    private LocalDateTime startedAt;
    /** 进入终态时间。 */
    private LocalDateTime finishedAt;
    /** 超时判定时间。 */
    private LocalDateTime timeoutAt;
}
