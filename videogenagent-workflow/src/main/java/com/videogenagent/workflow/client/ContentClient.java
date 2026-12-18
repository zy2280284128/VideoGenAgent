package com.videogenagent.workflow.client;

import com.videogenagent.common.api.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@FeignClient(name = "videogenagent-content", path = "/content")
public interface ContentClient {

    @PostMapping("/project")
    R<Map> createProject(@RequestBody Map<String, Object> body);

    @GetMapping("/{projectId}")
    R<Map> aggregate(@PathVariable("projectId") Long projectId);

    @PostMapping("/{projectId}/script")
    R<Void> saveScript(@PathVariable("projectId") Long projectId, @RequestBody Map<String, Object> body);

    @PostMapping("/{projectId}/characters")
    R<Void> saveCharacters(@PathVariable("projectId") Long projectId, @RequestBody List<Map<String, Object>> body);

    @PostMapping("/{projectId}/storyboards")
    R<Void> saveStoryboards(@PathVariable("projectId") Long projectId, @RequestBody List<Map<String, Object>> body);

    @PutMapping("/storyboard/{id}/asset")
    R<Void> updateAsset(@PathVariable("id") Long id, @RequestBody Map<String, String> body);

    /** 保存草稿 / AI 原始输出（MongoDB 松散结构载荷） */
    @PostMapping("/draft")
    R<Void> saveDraft(@RequestBody Map<String, Object> body);
}
