package com.videogenagent.workflow.agent;

import lombok.Getter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 会话上下文：短期记忆 + 推理轨迹容器。
 *
 * <p>记忆分层（对应岗位“记忆/上下文管理”考点）：
 * <ul>
 *   <li>短期记忆：本次任务内累积的大纲、角色、分镜等中间产物，挂在 {@link #memory}；</li>
 *   <li>长期记忆：角色人设/语料经 RAG 入库，跨任务按相似度召回。</li>
 * </ul>
 */
@Getter
public class AgentContext {

    private final String taskId;
    private final String synopsis;

    /** 短期记忆：key → 中间产物 */
    private final Map<String, Object> memory = new HashMap<>();

    /** 推理轨迹 */
    private final List<TrajectoryEntry> trajectory = new ArrayList<>();

    private int step = 0;

    public AgentContext(String taskId, String synopsis) {
        this.taskId = taskId;
        this.synopsis = synopsis;
    }

    /** 写入短期记忆 */
    public void remember(String key, Object value) {
        memory.put(key, value);
    }

    /** 读取短期记忆 */
    @SuppressWarnings("unchecked")
    public <T> T recall(String key) {
        return (T) memory.get(key);
    }

    /** 追加一条轨迹，返回步骤号 */
    public int addTrajectory(TrajectoryEntry entry) {
        trajectory.add(entry);
        return entry.getStep();
    }

    /** 自增并返回下一步步骤号 */
    public int nextStep() {
        return ++step;
    }
}
