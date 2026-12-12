package com.qznu.jobhelper.common.exception;

import lombok.Getter;

/**
 * 已登录但账号失效或权限不足。
 */
@Getter
public class ForbiddenException extends RuntimeException {

    private final String reason;

    private ForbiddenException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    /** 账号被禁用、逻辑注销或数据库状态不再允许访问。 */
    public static ForbiddenException accountInvalid() {
        return new ForbiddenException("账号已被禁用或注销", "ACCOUNT_INVALID");
    }

    /** 已登录用户访问不属于自己的资源，或普通用户访问管理端接口。 */
    public static ForbiddenException forbidden() {
        return new ForbiddenException("无权访问该资源", "FORBIDDEN");
    }
}
