package com.videogenagent.workflow.client;

import com.videogenagent.common.api.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

/**
 * 模型服务 Feign 客户端。
 * 响应体为 {data: {data: 产物, usage: 用量}, ...}，工具层从嵌套 Map 取产物与用量。
 */
@FeignClient(name = "videogenagent-llm", path = "/llm")
public interface LlmClient {

    @PostMapping("/decompose")
    R<Map> decompose(@RequestBody Map<String, Object> body);

    @PostMapping("/characters")
    R<Map> characters(@RequestBody Map<String, Object> body);

    @PostMapping("/storyboard")
    R<Map> storyboard(@RequestBody Map<String, Object> body);

    @PostMapping("/embed")
    R<List<List<Double>>> embed(@RequestBody Map<String, List<String>> body);

    /** 通用对话（Agent ReAct 决策 / 多轮上下文）；响应 data 内含 content 与 usage */
    @PostMapping("/chat")
    R<Map> chat(@RequestBody Map<String, Object> body);
}
