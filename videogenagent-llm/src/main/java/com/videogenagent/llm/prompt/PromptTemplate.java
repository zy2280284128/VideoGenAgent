package com.videogenagent.llm.prompt;

import com.videogenagent.llm.provider.Message;
import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prompt 模板（Prompt Engineering 基础组件）。
 *
 * <p>职责：系统提示词与变量占位符分离、few-shot 示例挂载、统一渲染。
 * 占位符格式 {@code {{var}}}，渲染时从 vars 取值替换；未提供的变量留空。</p>
 *
 * <p>教学要点：真实工程中 Prompt 会外置到配置/模板文件并做版本管理，
 * 这里用对象内聚模板，结构与外置模板一致，便于迁移。</p>
 */
@Data
@Builder
public class PromptTemplate {

    /** 模板标识，如 decompose / characters / storyboard */
    private String name;

    /** 系统提示词模板，可含 {{变量}} 占位 */
    private String systemTemplate;

    /** few-shot 示例（多轮 user/assistant），可空 */
    @Builder.Default
    private List<Message> fewShot = new ArrayList<>();

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)\\}\\}");

    /** 渲染系统提示词，替换占位符 */
    public String renderSystem(Map<String, Object> vars) {
        if (systemTemplate == null) return "";
        Matcher m = PLACEHOLDER.matcher(systemTemplate);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String key = m.group(1);
            Object val = vars == null ? null : vars.get(key);
            m.appendReplacement(sb, Matcher.quoteReplacement(val == null ? "" : String.valueOf(val)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * 构造完整消息列表：渲染后的 system + few-shot 示例。
     * 业务侧再追加当前 user 消息。
     */
    public List<Message> buildMessages(Map<String, Object> vars) {
        List<Message> messages = new ArrayList<>();
        String system = renderSystem(vars);
        if (!system.isBlank()) {
            messages.add(Message.system(system));
        }
        if (fewShot != null) {
            messages.addAll(fewShot);
        }
        return messages;
    }
}
