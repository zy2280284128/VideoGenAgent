package com.videogenagent.workflow.agent;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 推理轨迹条目：记录 Agent 一步思考/行动/观察/反思。
 * 对应 Agent 轨迹（Trajectory）观测与后续评测的数据基础。
 */
@Data
public class TrajectoryEntry {

    /** 步骤序号，从 1 开始 */
    private int step;

    /** 阶段：THOUGHT / ACTION / OBSERVATION / REFLECTION */
    private String phase;

    /** 调用的工具名（非工具步骤为 null） */
    private String toolName;

    /** 入参快照 */
    private Map<String, Object> args;

    /** 观察结果摘要/产物引用 */
    private Object observation;

    /** 备注或反思结论（校验是否通过、失败原因等） */
    private String note;

    /** 模型用量快照（非模型步骤为 null） */
    private UsageSnapshot usage;

    /** 耗时（毫秒） */
    private long elapsedMs;

    /** 时间戳 */
    private LocalDateTime timestamp = LocalDateTime.now();

    public static TrajectoryEntry of(int step, String phase, String toolName,
                                     Map<String, Object> args, Object observation,
                                     String note, UsageSnapshot usage, long elapsedMs) {
        TrajectoryEntry e = new TrajectoryEntry();
        e.step = step;
        e.phase = phase;
        e.toolName = toolName;
        e.args = args;
        e.observation = observation;
        e.note = note;
        e.usage = usage;
        e.elapsedMs = elapsedMs;
        return e;
    }
}
