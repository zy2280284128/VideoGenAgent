package com.videogenagent.workflow.controller;

import com.videogenagent.common.api.R;
import com.videogenagent.workflow.agent.TrajectoryEntry;
import com.videogenagent.workflow.eval.EvalCase;
import com.videogenagent.workflow.eval.EvalReport;
import com.videogenagent.workflow.eval.EvalService;
import com.videogenagent.workflow.schedule.ReportQueryService;
import com.videogenagent.workflow.service.WorkflowService;
import com.videogenagent.workflow.session.SessionMessage;
import com.videogenagent.workflow.task.TaskDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/workflow")
@RequiredArgsConstructor
public class WorkflowController {

    private final WorkflowService workflowService;
    private final EvalService evalService;
    private final ReportQueryService reportQueryService;

    /** 自动化评测报告：产物合格率 / 工具成功率 / 关键词命中率 / 耗时与 token */
    @GetMapping("/eval/report")
    public R<EvalReport> evalReport() {
        return R.ok(evalService.report());
    }

    /** 离线评测集用例清单（回归基准） */
    @GetMapping("/eval/cases")
    public R<List<EvalCase>> evalCases() {
        return R.ok(evalService.loadCases());
    }

    /** 定时日报列表（按日期倒序的任务统计快照） */
    @GetMapping("/report/daily")
    public R<List<Map<String, Object>>> dailyReports() {
        return R.ok(reportQueryService.listDailyReports());
    }

    /** 最新一条阈值预警；无越界记录时 data 为 null */
    @GetMapping("/report/alert")
    public R<Map<String, Object>> latestAlert() {
        return R.ok(reportQueryService.latestAlert());
    }

    /** 报表开关与阈值配置（Webhook 仅回是否已配置） */
    @GetMapping("/report/thresholds")
    public R<Map<String, Object>> thresholds() {
        return R.ok(reportQueryService.thresholds());
    }

    /** 提交生成任务（默认 Agent 编排路径）：梗概 → 异步跑完整流程；sessionId 关联多轮历史 */
    @PostMapping("/run")
    public R<Map<String, String>> run(@RequestBody Map<String, Object> body) {
        String taskId = workflowService.runAgent(
                str(body.get("synopsis")), num(body.get("episodeCount")),
                num(body.get("episodeDuration")), str(body.get("sessionId")));
        return R.ok(Map.of("taskId", taskId));
    }

    /** 提交生成任务（固定流水线路径，与 Agent 编排对照） */
    @PostMapping("/run-pipeline")
    public R<Map<String, String>> runPipeline(@RequestBody Map<String, Object> body) {
        String taskId = workflowService.runPipeline(
                str(body.get("synopsis")), num(body.get("episodeCount")),
                num(body.get("episodeDuration")), str(body.get("sessionId")));
        return R.ok(Map.of("taskId", taskId));
    }

    /** 查询会话多轮对话历史 */
    @GetMapping("/session/{sessionId}/messages")
    public R<List<SessionMessage>> sessionMessages(@PathVariable("sessionId") String sessionId) {
        return R.ok(workflowService.sessionMessages(sessionId));
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private Integer num(Object o) {
        if (o == null) return null;
        try {
            return Integer.valueOf(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 任务成功率 / 成本聚合统计（看板指标） */
    @GetMapping("/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(workflowService.stats());
    }

    /** 查询任务状态、用量与结果（含推理轨迹） */
    @GetMapping("/task/{taskId}")
    public R<TaskDTO> task(@PathVariable("taskId") String taskId) {
        TaskDTO task = workflowService.getTask(taskId);
        if (task != null) {
            // 进行中也实时回填已落库产物，避免中间阶段编排画布空态；聚合失败则保留已有 result
            if (task.getProjectId() != null) {
                try {
                    task.setResult(workflowService.getAggregate(task.getProjectId()));
                } catch (Exception ex) {
                    // 聚合暂不可用，降级保留任务内已有产物
                }
            }
            task.setTrajectory(workflowService.getTrajectory(taskId));
        }
        return R.ok(task);
    }

    /** 单独查询任务推理轨迹 */
    @GetMapping("/task/{taskId}/trajectory")
    public R<List<TrajectoryEntry>> trajectory(@PathVariable("taskId") String taskId) {
        return R.ok(workflowService.getTrajectory(taskId));
    }

    /** 查询项目聚合内容 */
    @GetMapping("/project/{projectId}")
    public R<Map<Object, Object>> project(@PathVariable("projectId") Long projectId) {
        return R.ok(workflowService.getAggregate(projectId));
    }
}
