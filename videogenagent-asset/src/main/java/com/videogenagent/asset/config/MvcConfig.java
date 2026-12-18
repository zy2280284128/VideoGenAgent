package com.videogenagent.asset.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 本地素材静态访问映射：/asset/files/** → 存储目录
 */
@Configuration
@RequiredArgsConstructor
public class MvcConfig implements WebMvcConfigurer {

    private final AssetProperties props;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = "file:" + props.getStorageDir().replace('\\', '/') + "/";
        registry.addResourceHandler("/asset/files/**").addResourceLocations(location);
    }
}
