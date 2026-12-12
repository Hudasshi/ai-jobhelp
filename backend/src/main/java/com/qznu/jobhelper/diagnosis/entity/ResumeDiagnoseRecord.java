package com.qznu.jobhelper.diagnosis.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 简历诊断记录。
 *
 * <p>即使用户之后删除简历或注销账号，诊断元数据仍会保留；
 * 正文在账号注销或保留期结束后清空，防止隐私长期滞留。</p>
 */
@Getter
@Setter
@TableName("resume_diagnose_record")
public class ResumeDiagnoseRecord {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户；注销脱敏后可为空。 */
    private Long userId;
    /** 诊断时的用户名快照。 */
    private String usernameSnapshot;
    /** 诊断时的岗位标题快照。 */
    private String positionSnapshot;
    /** 来源简历版本 ID。 */
    private Long resumeId;
    /** 可选岗位目标 ID。 */
    private Long jobTargetId;
    /** 可选投递记录 ID。 */
    private Long deliveryId;
    /** 生成该报告的异步任务 ID。 */
    private Long taskId;
    /** 四维加权总分。 */
    private Integer score;
    /** 完整报告 JSON，保留期结束后清空。 */
    private String reportJson;
    /** success/degraded/failed。 */
    private String status;
    /** 失败原因。 */
    private String failReason;
    /** 本次诊断耗时秒数。 */
    private Integer costSeconds;
    /** 本次调用估算 token 数。 */
    private Integer tokens;
    /** 创建时间。 */
    private LocalDateTime createdAt;
}
