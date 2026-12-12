package com.qznu.jobhelper.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 岗位目标。
 *
 * <p>同一用户的“公司 + 岗位”只保留一份 JD，投递、诊断和面试都复用该记录。</p>
 */
@Getter
@Setter
@TableName("job_target")
public class JobTarget {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户。 */
    private Long userId;
    /** 公司名称。 */
    private String company;
    /** 岗位名称。 */
    private String position;
    /** 岗位 JD 原文。 */
    private String jdRaw;
    /** 从 JD 提取的技能标签，逗号分隔。 */
    private String skills;
    /** 从 JD 提取的岗位亮点，JSON 或分隔文本。 */
    private String highlights;
    /** 投递截止日期。 */
    private LocalDate deadline;
    /** 创建时间。 */
    private LocalDateTime createdAt;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
