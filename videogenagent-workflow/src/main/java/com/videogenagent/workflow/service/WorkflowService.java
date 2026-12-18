package com.videogenagent.workflow.service;

import com.videogenagent.workflow.agent.TrajectoryEntry;
import com.videogenagent.workflow.agent.TrajectoryStore;
import com.videogenagent.workflow.client.ContentClient;
import com.videogenagent.workflow.dispatch.TaskDispatchGateway;
import com.videogenagent.workflow.dispatch.TaskMessage;
import com.videogenagent.workflow.session.SessionMemoryService;
import com.videogenagent.workflow.session.SessionMessage;
import com.videogenagent.workflow.task.TaskDTO;
import com.videogenagent.workflow.task.TaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 编排服务：提交任务并异步执行，任务状态写入 Redis。
 * 提供两条执行路径：固定流水线（PipelineRunner）与 Agent 编排（AgentRunner）。
 * 任务下发统一经 {@link TaskDispatchGateway}，可在本地线程池与 MQ 后端间切换。
 */
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private final ContentClient contentClient;
    private final TaskService taskService;
    private final TrajectoryStore trajectoryStore;
    private final TaskDispatchGateway dispatchGateway;
    private final SessionMemoryService sessionMemoryService;

    /** 提交一次生成任务（Agent 编排路径），返回 taskId，流程异步执行 */
    public String runAgent(String synopsis, Integer episodeCount, Integer episodeDuration, String sessionId) {
        String taskId = taskService.create();
        String session = normalizeSession(sessionId, taskId);
        sessionMemoryService.append(session, "user", synopsis, taskId);
        dispatchGateway.dispatch(new TaskMessage(taskId, TaskMessage.ROUTE_AGENT, synopsis,
                episodeCount, episodeDuration, traceIdOf(taskId), session));
        return taskId;
    }

    /** 提交一次生成任务（固定流水线路径，对照用） */
    public String runPipeline(String synopsis, Integer episodeCount, Integer episodeDuration, String sessionId) {
        String taskId = taskService.create();
        String session = normalizeSession(sessionId, taskId);
        sessionMemoryService.append(session, "user", synopsis, taskId);
        dispatchGateway.dispatch(new TaskMessage(taskId, TaskMessage.ROUTE_PIPELINE, synopsis,
                episodeCount, episodeDuration, traceIdOf(taskId), session));
        return taskId;
    }

    /** 会话 ID 缺省回退为任务 ID，保证多轮历史可关联 */
    private String normalizeSession(String sessionId, String taskId) {
        return (sessionId == null || sessionId.isBlank()) ? taskId : sessionId;
    }

    /** 取任务记录里的 traceId，随消息透传，便于跨 MQ 链路排障 */
    private String traceIdOf(String taskId) {
        TaskDTO task = taskService.get(taskId);
        return task == null ? null : task.getTraceId();
    }

    public TaskDTO getTask(String taskId) {
        return taskService.get(taskId);
    }

    /** 查询任务推理轨迹 */
    public List<TrajectoryEntry> getTrajectory(String taskId) {
        return trajectoryStore.list(taskId);
    }

    public Map<Object, Object> getAggregate(Long projectId) {
        return contentClient.aggregate(projectId).getData();
    }

    /** 任务成功率 / 成本聚合统计（供监控看板） */
    public Map<String, Object> stats() {
        return taskService.stats();
    }

    /** 查询会话多轮对话历史 */
    public List<SessionMessage> sessionMessages(String sessionId) {
        return sessionMemoryService.list(sessionId);
    }
}
