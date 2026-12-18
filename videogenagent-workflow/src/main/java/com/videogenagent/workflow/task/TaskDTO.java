package com.videogenagent.workflow.task;

import com.videogenagent.workflow.agent.TrajectoryEntry;
import lombok.Data;

import java.util.List;

@Data
public class TaskDTO {

    private String taskId;
    private Long projectId;

    /** QUEUED / DECOMPOSING / DESIGNING / STORYBOARDING / IMAGING / VIDEOING / DONE / FAILED */
    private String status;

    private String message;
    private String traceId;
    private Object result;

    /** 模型调用累计输出 token */
    private long totalTokens;

    /** 任务总耗时（毫秒） */
    private long elapsedMs;

    /** 工具调用次数 */
    private int toolCalls;

    /** 推理轨迹（查询任务时按需回填） */
    private List<TrajectoryEntry> trajectory;
}
