package com.qznu.jobhelper.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 注销请求，要求再次输入当前用户名。
 *
 * <p>用户名是二次确认而不是身份凭据；真正的账号归属仍从 JWT 和数据库
 * 实时状态中获取，防止请求体伪造他人用户名。</p>
 *
 * @param username 用于二次确认的当前用户名
 */
public record DeleteOwnDataRequest(
        @NotBlank(message = "用户名不能为空") String username
) {
}
