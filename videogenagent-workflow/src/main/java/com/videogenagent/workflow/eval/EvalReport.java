package com.videogenagent.workflow.eval;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 评测报告：逐条样例指标 + 汇总指标。
 * 指标口径：
 * <ul>
 *   <li>产物合格率：三模块（解构/角色/分镜）必填字段完整度均达标、且产物非空的样例占比；</li>
 *   <li>工具成功率：轨迹内工具调用成功次数 / 工具调用总次数；</li>
 *   <li>RAG 命中率：产物文本覆盖期望关键词的比例；</li>
 *   <li>平均耗时 / 总 token：来自任务用量快照。</li>
 * </ul>
 */
@Data
public class EvalReport {

    private LocalDateTime generatedAt = LocalDateTime.now();

    /** 评测样本数 */
    private int sampleCount;

    /** 汇总指标 */
    private Summary summary;

    /** 逐条样例结果 */
    private List<SampleResult> samples;

    @Data
    public static class Summary {
        /** 任务成功率（DONE / 已结束） */
        private double successRate;
        /** 产物合格率（三模块完整度达标样例占比） */
        private double artifactPassRate;
        /** 工具成功率 */
        private double toolSuccessRate;
        /** RAG 关键词命中率 */
        private double ragHitRate;
        /** 平均耗时（毫秒） */
        private long avgElapsedMs;
        /** 总 token */
        private long totalTokens;
    }

    @Data
    public static class SampleResult {
        private String caseId;
        /** 任务状态（QUEUED/DECOMPOSING/.../DONE/FAILED） */
        private String status;
        /** 是否通过产物合格率校验 */
        private boolean passed;
        /** 解构完整度 0-1 */
        private double episodeCompleteness;
        /** 角色完整度 0-1 */
        private double characterCompleteness;
        /** 分镜完整度 0-1 */
        private double storyboardCompleteness;
        /** 关键词命中率 0-1（无期望关键词时为 null） */
        private Double keywordHit;
        /** 工具成功率 0-1（无轨迹时为 null） */
        private Double toolSuccess;
        private long elapsedMs;
        private long tokens;
        private String note;
    }
}
