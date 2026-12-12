package com.qznu.jobhelper.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 简历版本。
 *
 * <p>contentJson 是精确的结构化快照，contentMd 仅用于展示与导出。
 * 诊断和打印都以快照为准，能力库后续变化不会回写历史版本。</p>
 */
@Getter
@Setter
@TableName("user_resume")
public class UserResume {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户。 */
    private Long userId;
    /** 用户给版本起的名称。 */
    private String name;
    /** 来源：upload 上传、generate AI 生成、diagnose 诊断合成。 */
    private String sourceType;
    /** 状态：parsing 解析中、ready 可用、failed 失败。 */
    private String status;
    /** 目标岗位快照。 */
    private String targetPosition;
    /** 结构化条目快照，诊断和打印的事实源。 */
    private String contentJson;
    /** 由结构化条目生成的 Markdown 展示正文。 */
    private String contentMd;
    /** 上传文件的相对路径；纯生成版本为空。 */
    private String filePath;
    /** 上传文件的原始文本，用于重新解析。 */
    private String rawText;
    /** 同步状态，0 表示普通版本。 */
    private Integer syncStatus;
    /** 逻辑删除标记。 */
    @TableLogic
    private Integer deleted;
    /** 创建时间。 */
    private LocalDateTime createdAt;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
