package com.videogenagent.workflow.client;

import com.videogenagent.common.api.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

@FeignClient(name = "videogenagent-rag", path = "/rag")
public interface RagClient {

    @PostMapping("/upsert")
    R<Void> upsert(@RequestBody Map<String, String> body);

    @PostMapping("/search")
    R<List<Map<String, Object>>> search(@RequestBody Map<String, Object> body);

    /** 召回 TopK 片段并拼接为 grounding 上下文串，供编剧 Prompt 引用 */
    @PostMapping("/context")
    R<String> context(@RequestBody Map<String, Object> body);
}
