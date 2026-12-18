package com.videogenagent.workflow.agent;

import lombok.Builder;
import lombok.Data;

/**
 * 工具定义（Function Calling 工具描述）。
 *
 * <p>对应 OpenAI/Ollama Function Calling 中的 function 元数据：
 * 名称、用途描述、参数 schema；执行逻辑由 {@link ToolExecutor} 注入。</p>
 */
@Data
@Builder
public class ToolSpec {

    /** 工具唯一标识，如 draw_image */
    private String name;

    /** 工具用途描述，供模型理解何时调用 */
    private String description;

    /** 参数 schema 描述（参数名 → 类型/含义），文本形式便于展示与调试 */
    private String parameters;

    /** 执行器 */
    private ToolExecutor executor;

    /** 拼成给模型/调试用的单行描述 */
    public String describe() {
        return "- " + name + "：" + description + (parameters == null || parameters.isBlank() ? "" : "；参数：" + parameters);
    }
}
