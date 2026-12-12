package com.qznu.jobhelper.ability.admin.dto;

/**
 * @author HU
 * @version 1.0
 * @date 2026/12/9 21:01
 * @description 后端删除请求 DTO
 */
import jakarta.validation.constraints.NotBlank;

public record AdminDeleteUserRequest(
        @NotBlank(message = "请输入要删除的用户名") String username
) {
}