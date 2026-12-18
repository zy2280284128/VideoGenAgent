package com.videogenagent.workflow.dispatch;

/**
 * 任务下发消息载体。
 *
 * @param taskId         任务 ID（Redis 任务键 wf:task:{taskId}）
 * @param route          执行路径：{@code agent}（Agent 编排）/ {@code pipeline}（固定流水线）
 * @param synopsis       一句话梗概
 * @param episodeCount   设定集数
 * @param episodeDuration 每集时长（秒）
 * @param traceId        链路追踪 ID，跨 MQ 消息透传
 * @param sessionId      会话 ID，关联多轮对话历史（可空）
 */
public record TaskMessage(String taskId, String route, String synopsis,
                          Integer episodeCount, Integer episodeDuration, String traceId,
                          String sessionId) {

    public static final String ROUTE_AGENT = "agent";
    public static final String ROUTE_PIPELINE = "pipeline";
}
