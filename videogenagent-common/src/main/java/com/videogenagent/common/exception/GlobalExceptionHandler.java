package com.videogenagent.common.exception;

import com.videogenagent.common.api.R;
import com.videogenagent.common.api.ResultCode;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

/**
 * 全局异常处理：统一兜底返回 R，异常详情带 traceId 入日志，不向前端泄漏内部堆栈文案。
 *
 * <p>分级：
 * <ul>
 *   <li>业务异常 {@link BizException}：透传业务码与可读文案；</li>
 *   <li>参数校验异常：聚合字段错误信息返回 400；</li>
 *   <li>未捕获异常：返回通用文案，详情记日志（traceId 可追踪）。</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public R<Void> handleBiz(BizException e) {
        log.warn("业务异常 code={} msg={}", e.getCode(), e.getMessage());
        return R.fail(e.getCode(), e.getMessage());
    }

    /** @Validated 对象约束失败（@RequestBody 校验） */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public R<Void> handleValid(MethodArgumentNotValidException e) {
        String msg = firstFieldError(e.getBindingResult().getFieldErrors());
        log.warn("参数校验失败: {}", msg);
        return R.fail(ResultCode.PARAM_INVALID, msg);
    }

    /** 表单 / 对象绑定校验失败 */
    @ExceptionHandler(BindException.class)
    public R<Void> handleBind(BindException e) {
        String msg = firstFieldError(e.getBindingResult().getFieldErrors());
        log.warn("参数绑定失败: {}", msg);
        return R.fail(ResultCode.PARAM_INVALID, msg);
    }

    /** 方法参数约束校验失败（@RequestParam / @PathVariable 注解） */
    @ExceptionHandler(ConstraintViolationException.class)
    public R<Void> handleViolation(ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream()
                .map(v -> v.getMessage())
                .findFirst()
                .orElse(ResultCode.PARAM_INVALID.getMessage());
        log.warn("约束校验失败: {}", msg);
        return R.fail(ResultCode.PARAM_INVALID, msg);
    }

    @ExceptionHandler(Exception.class)
    public R<Void> handleException(Exception e) {
        // 内部异常详情只入日志，前端只拿通用文案 + traceId
        log.error("系统内部异常", e);
        return R.fail(ResultCode.INTERNAL_ERROR, "系统内部异常，请稍后重试");
    }

    private String firstFieldError(List<FieldError> errors) {
        if (errors == null || errors.isEmpty()) {
            return ResultCode.PARAM_INVALID.getMessage();
        }
        FieldError fe = errors.get(0);
        return fe.getDefaultMessage() == null ? fe.getField() + " 不合法" : fe.getDefaultMessage();
    }
}
