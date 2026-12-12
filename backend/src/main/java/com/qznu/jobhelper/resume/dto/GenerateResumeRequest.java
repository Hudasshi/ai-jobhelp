package com.qznu.jobhelper.resume.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 异步生成简历草稿请求。
 *
 * <p>entryIds 必须全部是当前用户已确认且启用的能力条目；jobTargetId 和 jdText
 * 都是可选上下文，不能把其他用户的私有数据带进生成任务。</p>
 *
 * @param entryIds    参与生成的能力条目主键集合，至少一条
 * @param jobTargetId 可选的目标岗位记录
 * @param jdText      可选的目标 JD，最长 8000 字
 */
public record GenerateResumeRequest(
        @NotEmpty(message = "至少选择一个能力条目") List<Long> entryIds,
        Long jobTargetId,
        @Size(max = 8000, message = "JD不能超过8000字") String jdText
) {
}
