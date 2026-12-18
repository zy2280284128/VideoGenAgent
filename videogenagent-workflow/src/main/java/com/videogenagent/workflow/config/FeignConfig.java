package com.videogenagent.workflow.config;

import feign.Request;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Feign 调用超时显式配置。
 *
 * <p>模型侧走 CPU 推理，单次结构化生成可能数十秒到数分钟；
 * 显式注入 {@link Request.Options}，避免未读取到 yml 配置时落到 Feign 默认 60s readTimeout。
 */
@Configuration
public class FeignConfig {

    @Bean
    public Request.Options feignRequestOptions() {
        return new Request.Options(
                5_000, TimeUnit.MILLISECONDS,      // connectTimeout
                600_000, TimeUnit.MILLISECONDS,    // readTimeout
                true                                // followRedirects
        );
    }
}
