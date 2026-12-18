package com.videogenagent.common.trace;

import org.apache.skywalking.apm.toolkit.trace.TraceContext;
import org.slf4j.MDC;

import java.util.UUID;

/**
 * 链路追踪工具。
 *
 * <p>口径：本工程默认<b>不挂载 SkyWalking Java 探针（agent）</b>，链路标识走手写 traceId
 * 贯通（请求头 {@code X-Trace-Id} → MDC → Feign 透传 → 网关回写 → 日志 pattern）。
 * 若将来挂载探针，{@link TraceContext} 提供的 traceId 会被优先采用，两套口径兼容。
 */
public final class TraceUtil {

    public static final String MDC_KEY = "traceId";
    public static final String HEADER_TRACE_ID = "X-Trace-Id";

    private TraceUtil() {
    }

    /**
     * 当前链路 traceId：探针上下文 → MDC 已有值 → 手写短码；并写入 MDC 供日志输出。
     */
    public static String traceId() {
        String id = fromSkyWalking();
        if (id == null || id.isBlank()) {
            id = MDC.get(MDC_KEY);
        }
        if (id == null || id.isBlank()) {
            id = generate();
        }
        MDC.put(MDC_KEY, id);
        return id;
    }

    /**
     * 入口解析 traceId：优先沿用请求头透传值，其次探针上下文，缺省生成手写短码；绑定 MDC。
     */
    public static String resolve(String headerId) {
        String id = (headerId == null || headerId.isBlank()) ? fromSkyWalking() : headerId;
        if (id == null || id.isBlank()) {
            id = generate();
        }
        MDC.put(MDC_KEY, id);
        return id;
    }

    /** 探针上下文取 traceId；无探针 / 未采样 / 异常时返回 null，不影响业务 */
    private static String fromSkyWalking() {
        try {
            String id = TraceContext.traceId();
            if (id == null || id.isBlank() || "N/A".equals(id)) {
                return null;
            }
            return id;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 手写 traceId：UUID 去横线取前 16 位，demo 阶段足够对齐日志 */
    private static String generate() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /** 绑定当前 traceId 到 MDC，供日志 pattern 输出 */
    public static void bindMdc() {
        traceId();
    }

    public static void clearMdc() {
        MDC.remove(MDC_KEY);
    }
}
