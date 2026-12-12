package com.qznu.jobhelper.common.exception;

import lombok.Getter;

/**
 * 可预期的业务异常。
 *
 * <p>业务异常使用 HTTP 200 + JSON code 表达，目的是让前端统一通过响应体处理
 * “参数错误、冲突、配额耗尽”等业务分支；HTTP 401/403/500 只用于认证、授权和系统故障。</p>
 */
@Getter
public class BizException extends RuntimeException {

    private final int code;

    private BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    /** 参数缺失、字段格式不合法。 */
    public static BizException badRequest(String message) {
        return new BizException(400, message);
    }

    /** 业务层要求重新登录时使用。 */
    public static BizException unauthorized(String message) {
        return new BizException(401, message);
    }

    /** 资源不存在，或资源不属于当前用户时对外统一使用该错误。 */
    public static BizException notFound(String message) {
        return new BizException(404, message);
    }

    /** 状态冲突，例如重复提交、任务已经进入终态。 */
    public static BizException conflict(String message) {
        return new BizException(409, message);
    }

    /** 今日 AI 配额不足。 */
    public static BizException quotaExceeded(String message) {
        return new BizException(422, message);
    }

    /** 触发调用频率或熔断保护。 */
    public static BizException tooManyRequests(String message) {
        return new BizException(429, message);
    }

    /** 其他可预期的业务失败，前端只展示提示信息。 */
    public static BizException business(String message) {
        return new BizException(1, message);
    }
}
