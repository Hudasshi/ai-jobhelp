package com.qznu.jobhelper.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改密码请求。
 *
 * <p>旧密码用于再次证明操作者是账号本人；新密码只保存 BCrypt 摘要，
 * 不会以明文落库或写入日志。</p>
 *
 * @param oldPassword 当前密码
 * @param newPassword 新密码，6～32 位
 */
public record ChangePasswordRequest(
        @NotBlank(message = "原密码不能为空") String oldPassword,
        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 32, message = "新密码长度必须为6~32位")
        String newPassword
) {
}
