package com.videogenagent.common.validation;

import com.videogenagent.common.api.ResultCode;
import com.videogenagent.common.exception.BizException;

/**
 * 参数前置校验工具：业务代码在进入核心逻辑前做断言，失败抛 {@link BizException}（PARAM_INVALID）。
 * 与 Bean Validation（@Validated）互补：后者用于表单/对象约束，本类用于过程式参数校验。
 */
public final class Assert {

    private Assert() {
    }

    /** 字符串非空白 */
    public static void notBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BizException(ResultCode.PARAM_INVALID, message);
        }
    }

    /** 对象非空 */
    public static void notNull(Object value, String message) {
        if (value == null) {
            throw new BizException(ResultCode.PARAM_INVALID, message);
        }
    }

    /** 条件为真，否则抛参数异常 */
    public static void isTrue(boolean condition, String message) {
        if (!condition) {
            throw new BizException(ResultCode.PARAM_INVALID, message);
        }
    }

    /** 整数落在 [min, max] 区间 */
    public static void range(Integer value, int min, int max, String message) {
        if (value == null || value < min || value > max) {
            throw new BizException(ResultCode.PARAM_INVALID, message);
        }
    }
}
