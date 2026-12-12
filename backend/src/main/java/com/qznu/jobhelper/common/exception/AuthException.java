package com.qznu.jobhelper.common.exception;

/**
 * 未登录或 Token 无效时抛出的认证异常。
 *
 * <p>该异常由全局异常处理器转换为 HTTP 401。提示文案刻意保持简短，
 * 不区分“没有 Token、签名错误、Token 过期”，避免向调用方泄露认证细节。</p>
 */
public class AuthException extends RuntimeException {

    /**
     * 使用统一的登录提示，前端可以据此跳转到登录页。
     */
    public AuthException() {
        super("请先登录");
    }
}
