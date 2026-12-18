package com.videogenagent.common.trace;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 服务入口链路过滤器：沿用请求头透传的 traceId，缺省生成手写短码，绑定 MDC 并回写响应头。
 * 请求结束清理 MDC，避免线程复用串号。
 */
public class TraceFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String traceId = TraceUtil.resolve(request.getHeader(TraceUtil.HEADER_TRACE_ID));
        response.setHeader(TraceUtil.HEADER_TRACE_ID, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            TraceUtil.clearMdc();
        }
    }
}
