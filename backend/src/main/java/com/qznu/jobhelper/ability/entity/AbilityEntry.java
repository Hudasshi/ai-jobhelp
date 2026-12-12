package com.qznu.jobhelper.ability.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 个人能力库条目。
 * <p>detailJson 保存六类条目各自的结构化明细，避免为每一种类型拆表。
 * 能力条目是简历合成与 AI 诊断的唯一事实源。</p>
 */
@Getter
@Setter
@TableName("ability_entry")
public class AbilityEntry {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户。 */
    private Long userId;
    /** 六类能力类型：education/internship/project/skill/certificate/other。 */
    private String entryType;
    /** 列表展示标题。 */
    private String title;
    /** 按 AbilityFieldContract 定义保存的结构化明细 JSON。 */
    private String detailJson;
    /** 来源：manual 手工录入，upload 简历解析等。 */
    private String source;
    /** 确认状态：pending 或 confirmed。 */
    private String status;
    /** 是否启用：1 启用，0 停用。 */
    private Integer enabled;
    /** 用户自定义排序号。 */
    private Integer sortNo;
    /** 溯源到哪个简历版本，版本删除后置空。 */
    private Long sourceResumeId;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
    /** 创建时间。 */
    private LocalDateTime createdAt;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
