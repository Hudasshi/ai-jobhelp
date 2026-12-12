package com.qznu.jobhelper.common.web;

import com.qznu.jobhelper.common.exception.AuthException;

/**
 * ThreadLocal 登录上下文。
 *
 * <p>必须由过滤器 finally 兜底清理，避免线程池复用线程时把上一个用户身份带给下一个请求。</p>
 */
public final class UserContext {

    /** 每个 Web 请求线程独立保存一份登录用户快照。 */
    private static final ThreadLocal<UserContextData> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    /** JwtInterceptor 校验成功后写入当前请求身份。 */
    public static void set(UserContextData data) {
        HOLDER.set(data);
    }

    /** 获取当前请求上下文；允许调用方自行判空。 */
    public static UserContextData get() {
        return HOLDER.get();
    }

    /** 获取当前登录用户 ID，未登录时抛出 401 认证异常。 */
    public static Long requireUserId() {
        UserContextData data = HOLDER.get();
        if (data == null) {
            throw new AuthException();
        }
        return data.userId();
    }

    /** 获取当前登录角色，管理端拦截器会使用该实时角色做二次校验。 */
    public static String requireRole() {
        UserContextData data = HOLDER.get();
        if (data == null) {
            throw new AuthException();
        }
        return data.role();
    }

    /** 获取审计用客户端 IP；匿名请求允许返回 null。 */
    public static String ip() {
        UserContextData data = HOLDER.get();
        return data == null ? null : data.ip();
    }

    /** 请求结束后必须移除 ThreadLocal，防止线程复用造成身份串号。 */
    public static void clear() {
        HOLDER.remove();
    }
}
