package com.videogenagent.llm.controller;

import cn.hutool.json.JSONUtil;
import com.videogenagent.common.api.R;
import com.videogenagent.llm.dto.ChatResult;
import com.videogenagent.llm.dto.LlmDtos.*;
import com.videogenagent.llm.dto.LlmResponse;
import com.videogenagent.llm.provider.Message;
import com.videogenagent.llm.service.LlmService;
import com.videogenagent.llm.service.ModelUsageRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/llm")
@RequiredArgsConstructor
public class LlmController {

    private final LlmService llmService;
    private final ModelUsageRecorder usageRecorder;

    /** 多模型灰度 / A-B 对比：按模型分组的调用次数、成功率、token 与平均耗时 */
    @GetMapping("/model/usage")
    public R<List<Map<String, Object>>> modelUsage() {
        return R.ok(usageRecorder.snapshot());
    }

    /** 剧集解构：梗概 → 大纲 JSON（可携带 RAG 召回的参考资料；响应带本次模型用量） */
    @PostMapping("/decompose")
    public R<LlmResponse<DecomposeResult>> decompose(@RequestBody Map<String, Object> body) {
        return R.ok(llmService.decompose(str(body.get("synopsis")), str(body.get("context")), num(body.get("episodeCount"))));
    }

    /** 角色设计：梗概 → 角色三视图 JSON（可携带 RAG 召回的参考资料） */
    @PostMapping("/characters")
    public R<LlmResponse<List<CharacterDesign>>> characters(@RequestBody Map<String, Object> body) {
        return R.ok(llmService.designCharacters(str(body.get("synopsis")), str(body.get("context"))));
    }

    /** 分镜规划：大纲 + 角色 → 分镜列表（可携带 RAG 召回的角色资料） */
    @PostMapping("/storyboard")
    public R<LlmResponse<List<StoryboardPlan>>> storyboard(@RequestBody Map<String, Object> body) {
        DecomposeResult decompose = toBean(body.get("decompose"), DecomposeResult.class);
        List<CharacterDesign> characters = toList(body.get("characters"), CharacterDesign.class);
        return R.ok(llmService.planStoryboard(decompose, characters, str(body.get("context")),
                num(body.get("episodeCount")), num(body.get("episodeDuration"))));
    }

    /** 文本向量化 */
    @PostMapping("/embed")
    public R<List<List<Double>>> embed(@RequestBody Map<String, List<String>> body) {
        return R.ok(llmService.embed(body.get("texts")));
    }

    /** 通用对话：Agent ReAct 决策 / 多轮上下文。入参 messages=[{role,content}]，deep 可选 */
    @PostMapping("/chat")
    public R<LlmResponse<ChatResult>> chat(@RequestBody Map<String, Object> body) {
        List<Message> messages = new ArrayList<>();
        Object raw = body.get("messages");
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    messages.add(new Message(str(m.get("role")), str(m.get("content"))));
                }
            }
        }
        boolean deep = Boolean.TRUE.equals(body.get("deep"));
        return R.ok(llmService.chat(messages, deep));
    }

    private <T> T toBean(Object o, Class<T> clazz) {
        return JSONUtil.toBean(JSONUtil.toJsonStr(o), clazz);
    }

    private <T> List<T> toList(Object o, Class<T> clazz) {
        return JSONUtil.parseArray(JSONUtil.toJsonStr(o)).toList(clazz);
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private Integer num(Object o) {
        if (o == null) return null;
        try {
            return Integer.valueOf(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
