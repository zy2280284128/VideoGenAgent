package com.videogenagent.common.feign;

import com.videogenagent.common.trace.TraceUtil;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.slf4j.MDC;

/**
 * Feign 调用链路透传：把当前 traceId 写入请求头 {@code X-Trace-Id}，
 * 下游服务入口过滤器沿用该值，实现跨服务链路串联（不依赖探针增强）。
 */
public class FeignTraceInterceptor implements RequestInterceptor {

    @Override
    public void apply(RequestTemplate template) {
        String id = MDC.get(TraceUtil.MDC_KEY);
        if (id == null || id.isBlank()) {
            id = TraceUtil.traceId();
        }
        template.header(TraceUtil.HEADER_TRACE_ID, id);
    }
}
