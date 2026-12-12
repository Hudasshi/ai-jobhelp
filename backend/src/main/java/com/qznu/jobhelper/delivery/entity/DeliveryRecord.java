package com.qznu.jobhelper.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 投递记录。
 *
 * <p>公司、岗位和 JD 不在此表冗余，统一回读 job_target；
 * statusHistory 用 JSON 保存每次状态变更，避免新增第 12 张表。</p>
 */
@Getter
@Setter
@TableName("delivery_record")
public class DeliveryRecord {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户。 */
    private Long userId;
    /** 关联的岗位目标，公司和岗位信息从该表读取。 */
    private Long jobTargetId;
    /** 六态：pending/applied/exam/interview/offer/rejected。 */
    private String status;
    /** 实际投递日期。 */
    private LocalDate deliveryDate;
    /** 笔试时间，可为空。 */
    private LocalDateTime examTime;
    /** 面试时间，可为空。 */
    private LocalDateTime interviewTime;
    /** 投递截止日期，可为空。 */
    private LocalDate deadline;
    /** 岗位技能要求快照。 */
    private String skillReq;
    /** 用户备注。 */
    private String remark;
    /** 状态变更历史 JSON。 */
    private String statusHistory;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
    /** 创建时间。 */
    private LocalDateTime createdAt;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
