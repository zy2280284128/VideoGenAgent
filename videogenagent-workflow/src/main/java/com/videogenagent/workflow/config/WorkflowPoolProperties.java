package com.videogenagent.workflow.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "workflow.pool")
public class WorkflowPoolProperties {
    private int coreSize = 2;
    private int maxSize = 4;
    private int queueCapacity = 50;
}
