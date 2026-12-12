package com.qznu.jobhelper.common.exception;

import com.qznu.jobhelper.common.result.Result;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 全局异常出口。
 *
 * <p>统一保证：业务失败和参数错误 HTTP 200；未认证 401；账号失效/越权 403；
 * 数据库或未知异常 500，并且不把 SQL、堆栈、密钥返回给浏览器。</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常保持 HTTP 200，让前端只处理统一响应体中的 code。
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Void>> handleBiz(BizException exception) {
        return ResponseEntity.ok(Result.fail(exception.getCode(), exception.getMessage()));
    }

    /** 未登录或 Token 无效使用真实 HTTP 401。 */
    @ExceptionHandler(AuthException.class)
    public ResponseEntity<Result<Void>> handleAuth(AuthException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Result.fail(401, exception.getMessage()));
    }

    /** 账号失效或越权使用真实 HTTP 403，并附带稳定 reason 供前端分支处理。 */
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Result<Void>> handleForbidden(ForbiddenException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.fail(403, exception.getMessage(), exception.getReason()));
    }

    /**
     * 汇总 Spring MVC 参数校验异常，取第一条校验消息返回 code=400。
     * 参数错误属于可预期业务分支，因此仍使用 HTTP 200。
     */
    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            BindException.class,
            ConstraintViolationException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class,
            MaxUploadSizeExceededException.class,
            MultipartException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<Result<Void>> handleValidation(Exception exception) {
        String message = "参数错误";
        if (exception instanceof MethodArgumentNotValidException validException) {
            FieldError fieldError = validException.getBindingResult().getFieldError();
            if (fieldError != null && fieldError.getDefaultMessage() != null) {
                message = fieldError.getDefaultMessage();
            }
        } else if (exception instanceof BindException bindException) {
            FieldError fieldError = bindException.getBindingResult().getFieldError();
            if (fieldError != null && fieldError.getDefaultMessage() != null) {
                message = fieldError.getDefaultMessage();
            }
        } else if (exception instanceof ConstraintViolationException violationException
                && !violationException.getConstraintViolations().isEmpty()) {
            message = violationException.getConstraintViolations().iterator().next().getMessage();
        } else if (exception instanceof MissingServletRequestPartException) {
            message = "请选择要上传的文件";
        } else if (exception instanceof MaxUploadSizeExceededException) {
            message = "上传文件不能超过10MB";
        } else if (exception instanceof MultipartException) {
            message = "上传请求格式不正确";
        }
        return ResponseEntity.ok(Result.fail(400, message));
    }

    /** 数据库异常写服务端日志，但只向前端返回脱敏后的统一提示。 */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Result<Void>> handleDataAccess(DataAccessException exception) {
        log.error("数据库访问异常", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.fail(500, "系统繁忙，请稍后重试"));
    }

    /** 兜底异常必须记录完整堆栈，响应体不得包含 SQL、类名或密钥。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnknown(Exception exception) {
        log.error("未处理的系统异常", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.fail(500, "系统繁忙，请稍后重试"));
    }
}
