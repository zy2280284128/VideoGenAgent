package com.videogenagent.gateway.filter;

import com.videogenagent.common.trace.TraceUtil;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 网关链路过滤器：入口缺 traceId 时生成手写短码，注入下游请求头并回写响应头，
 * 保证整条跨服务链路在请求头 {@code X-Trace-Id} 上对齐（不依赖探针增强）。
 */
@Component
public class TraceHeaderFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String id = exchange.getRequest().getHeaders().getFirst(TraceUtil.HEADER_TRACE_ID);
        if (id == null || id.isBlank()) {
            id = TraceUtil.resolve(null);
        }
        String traceId = id;

        ServerHttpRequest mutated = exchange.getRequest().mutate()
                .header(TraceUtil.HEADER_TRACE_ID, traceId)
                .build();
        ServerWebExchange mutatedExchange = exchange.mutate().request(mutated).build();
        mutatedExchange.getResponse().getHeaders().add(TraceUtil.HEADER_TRACE_ID, traceId);
        return chain.filter(mutatedExchange);
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
