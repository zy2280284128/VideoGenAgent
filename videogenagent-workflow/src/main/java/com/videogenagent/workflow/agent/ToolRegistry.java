package com.videogenagent.workflow.agent;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具注册表：Agent 可调用工具的统一登记与查找中心。
 *
 * <p>角色类比 LangChain Tool / OpenAI function：新增能力只需注册一个 {@link ToolSpec}，
 * Agent 循环通过工具名调用，无需改动编排内核。</p>
 */
@Component
public class ToolRegistry {

    private final Map<String, ToolSpec> tools = new ConcurrentHashMap<>();

    /** 注册工具（同名覆盖） */
    public void register(ToolSpec spec) {
        tools.put(spec.getName(), spec);
    }

    /** 按名查找工具 */
    public Optional<ToolSpec> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    /** 全部已注册工具 */
    public List<ToolSpec> listAll() {
        return new ArrayList<>(tools.values());
    }

    /** 汇总工具清单文本，可写入系统提示词供模型选择 */
    public String describeAll() {
        StringBuilder sb = new StringBuilder();
        for (ToolSpec t : tools.values()) {
            sb.append(t.describe()).append("\n");
        }
        return sb.toString().strip();
    }
}
