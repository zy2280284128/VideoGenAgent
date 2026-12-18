package com.videogenagent.common.api;

import lombok.Getter;

/**
 * 统一业务状态码
 */
@Getter
public enum ResultCode {

    SUCCESS(0, "成功"),
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限"),
    NOT_FOUND(404, "资源不存在"),
    INTERNAL_ERROR(500, "系统内部错误"),
    SERVICE_UNAVAILABLE(503, "服务暂不可用"),

    TASK_NOT_FOUND(1001, "任务不存在"),
    TASK_STATUS_ERROR(1002, "任务状态不允许该操作"),
    SESSION_NOT_FOUND(1003, "会话不存在"),
    MODEL_CALL_FAILED(2001, "模型调用失败"),
    ASSET_STORE_FAILED(3001, "素材存储失败"),
    DRAFT_NOT_FOUND(3002, "草稿不存在"),
    PARAM_INVALID(4000, "请求参数不合法"),
    EVAL_NOT_FOUND(4001, "评测任务不存在");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
