package com.videogenagent.rag.client;

import com.videogenagent.common.api.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

/**
 * 调用模型服务做向量化
 */
@FeignClient(name = "videogenagent-llm", path = "/llm")
public interface RagLlmClient {

    @PostMapping("/embed")
    R<List<List<Double>>> embed(@RequestBody Map<String, List<String>> body);
}
