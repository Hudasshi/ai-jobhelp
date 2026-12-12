package com.qznu.jobhelper.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 登录请求。
 *
 * @param username 登录用户名
 * @param password 明文密码，仅在本次请求内用于 BCrypt 校验
 */
public record LoginRequest(
        @NotBlank(message = "用户名不能为空") String username,
        @NotBlank(message = "密码不能为空") String password
) {
}
