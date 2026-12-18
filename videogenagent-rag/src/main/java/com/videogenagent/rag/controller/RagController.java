package com.videogenagent.rag.controller;

import com.videogenagent.common.api.R;
import com.videogenagent.rag.dto.HitDTO;
import com.videogenagent.rag.service.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/rag")
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;

    /** 知识入库（内部完成切分 → 向量化 → 落库） */
    @PostMapping("/upsert")
    public R<Void> upsert(@RequestBody Map<String, String> body) {
        ragService.upsert(body.get("bizType"), body.get("refId"), body.get("title"), body.get("content"));
        return R.ok();
    }

    /** 相似度检索（业务类型过滤 + 阈值 + TopK） */
    @PostMapping("/search")
    public R<List<HitDTO>> search(@RequestBody Map<String, Object> body) {
        String bizType = (String) body.get("bizType");
        String query = (String) body.get("query");
        int topK = body.get("topK") == null ? 5 : Integer.parseInt(body.get("topK").toString());
        return R.ok(ragService.search(bizType, query, topK));
    }

    /** 召回片段拼接为 grounding 上下文，供编剧 Prompt 引用 */
    @PostMapping("/context")
    public R<String> context(@RequestBody Map<String, Object> body) {
        String bizType = (String) body.get("bizType");
        String query = (String) body.get("query");
        int topK = body.get("topK") == null ? 5 : Integer.parseInt(body.get("topK").toString());
        return R.ok(ragService.buildContext(bizType, query, topK));
    }
}
