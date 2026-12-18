package com.videogenagent.workflow.eval;

import lombok.Data;

import java.util.List;

/**
 * 离线评测用例：梗概 + 期望约束（集数 / 最少镜头 / 期望关键词）。
 * 评测集存于 classpath `eval/eval-cases.json`，作为回归基准与回放基准。
 */
@Data
public class EvalCase {

    /** 用例编号 */
    private String id;

    /** 输入梗概 */
    private String synopsis;

    /** 期望约束 */
    private Expect expect;

    @Data
    public static class Expect {
        /** 期望集数 */
        private Integer episodeCount;
        /** 期望最少镜头数 */
        private Integer minShots;
        /** 产物文本应覆盖的关键词（RAG 命中率 / 内容覆盖校验用） */
        private List<String> requiredKeywords;
    }
}
