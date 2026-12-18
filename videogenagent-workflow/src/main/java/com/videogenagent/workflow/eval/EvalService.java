package com.videogenagent.workflow.eval;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.videogenagent.workflow.agent.TrajectoryEntry;
import com.videogenagent.workflow.agent.TrajectoryStore;
import com.videogenagent.workflow.task.TaskDTO;
import com.videogenagent.workflow.task.TaskService;
import com.videogenagent.workflow.eval.EvalReport.SampleResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 自动化评测服务：基于编排产物与推理轨迹计算合格率、工具成功率、关键词命中率等指标，
 * 输出可对比的评测报告，支撑模型 / Prompt / 工具链迭代回归。
 *
 * <p>本轮实现离线指标计算：以 Redis 历史任务产物为样本；接入模型回放后，可直接对评测集用例
 * 逐条调用编排链路，复用 {@link #evaluate} 得到同口径结果。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvalService {

    private static final String TASK_KEY_PREFIX = "wf:task:";
    /** 完整度达标阈值：必填字段非空比例下限 */
    private static final double COMPLETENESS_PASS = 0.6;

    private final TaskService taskService;
    private final TrajectoryStore trajectoryStore;
    private final StringRedisTemplate redisTemplate;

    /** 加载 classpath 评测集用例 */
    public List<EvalCase> loadCases() {
        try {
            String json = new String(
                    new ClassPathResource("eval/eval-cases.json").getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
            JSONObject root = JSONUtil.parseObj(json);
            JSONArray arr = root.getJSONArray("cases");
            List<EvalCase> cases = new ArrayList<>();
            if (arr != null) {
                for (Object o : arr) {
                    cases.add(JSONUtil.toBean(JSONUtil.toJsonStr(o), EvalCase.class));
                }
            }
            return cases;
        } catch (Exception e) {
            log.warn("评测集加载失败，按空集处理: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 生成历史任务离线评测报告 */
    public EvalReport report() {
        List<SampleResult> samples = new ArrayList<>();
        Set<String> keys = redisTemplate.keys(TASK_KEY_PREFIX + "*");
        if (keys != null) {
            for (String key : keys) {
                TaskDTO task = taskService.get(key.substring(TASK_KEY_PREFIX.length()));
                if (task == null) {
                    continue;
                }
                SampleResult sample = evaluate(toAggregate(task.getResult()),
                        trajectoryStore.list(task.getTaskId()), null);
                sample.setStatus(task.getStatus());
                sample.setElapsedMs(task.getElapsedMs());
                sample.setTokens(task.getTotalTokens());
                samples.add(sample);
            }
        }

        EvalReport report = new EvalReport();
        report.setSampleCount(samples.size());
        report.setSamples(samples);
        report.setSummary(summarize(samples));
        return report;
    }

    /**
     * 单样例指标计算。
     *
     * @param aggregate 聚合产物（project/script/characters/storyboards）
     * @param trajectory 推理轨迹（可为空）
     * @param expect 评测用例期望（可为空，空则跳过关键词命中）
     */
    public SampleResult evaluate(JSONObject aggregate, List<TrajectoryEntry> trajectory, EvalCase expect) {
        SampleResult s = new SampleResult();
        s.setCaseId(expect == null ? "history" : expect.getId());

        JSONObject script = aggregate == null ? null : aggregate.getJSONObject("script");
        JSONArray characters = aggregate == null ? null : aggregate.getJSONArray("characters");
        JSONArray storyboards = aggregate == null ? null : aggregate.getJSONArray("storyboards");

        double ep = episodesCompleteness(script);
        double ch = charactersCompleteness(characters);
        double sb = storyboardsCompleteness(storyboards);
        s.setEpisodeCompleteness(round(ep));
        s.setCharacterCompleteness(round(ch));
        s.setStoryboardCompleteness(round(sb));

        boolean artifactNonEmpty = hasItems(script == null ? null : script.getJSONArray("episodes"))
                && hasItems(characters) && hasItems(storyboards);
        boolean passed = artifactNonEmpty && ep >= COMPLETENESS_PASS && ch >= COMPLETENESS_PASS && sb >= COMPLETENESS_PASS;
        s.setPassed(passed);

        s.setToolSuccess(toolSuccess(trajectory));
        s.setKeywordHit(keywordHit(aggregate, expect));

        s.setNote(passed ? "产物完整度达标" : "产物缺失或字段完整度不足");
        return s;
    }

    // ---------------- 完整度计算 ----------------

    private double episodesCompleteness(JSONObject script) {
        JSONArray eps = script == null ? null : script.getJSONArray("episodes");
        if (!hasItems(eps)) return 0;
        String[] fields = {"title", "hook", "conflict", "cliffhanger", "reversal"};
        int filled = 0, total = 0;
        for (Object o : eps) {
            JSONObject ep = JSONUtil.parseObj(o);
            for (String f : fields) {
                total++;
                if (cn.hutool.core.util.StrUtil.isNotBlank(ep.getStr(f))) filled++;
            }
        }
        return total == 0 ? 0 : (double) filled / total;
    }

    private double charactersCompleteness(JSONArray characters) {
        if (!hasItems(characters)) return 0;
        String[] top = {"name", "profile"};
        String[] appearance = {"front", "side", "body", "back", "outfit", "color"};
        int filled = 0, total = 0;
        for (Object o : characters) {
            JSONObject c = JSONUtil.parseObj(o);
            for (String f : top) {
                total++;
                if (cn.hutool.core.util.StrUtil.isNotBlank(c.getStr(f))) filled++;
            }
            JSONObject ap = c.getJSONObject("appearance");
            for (String f : appearance) {
                total++;
                if (ap != null && cn.hutool.core.util.StrUtil.isNotBlank(ap.getStr(f))) filled++;
            }
        }
        return total == 0 ? 0 : (double) filled / total;
    }

    private double storyboardsCompleteness(JSONArray storyboards) {
        if (!hasItems(storyboards)) return 0;
        String[] fields = {"prompt", "role", "duration", "shotType"};
        int filled = 0, total = 0;
        for (Object o : storyboards) {
            JSONObject sb = JSONUtil.parseObj(o);
            for (String f : fields) {
                total++;
                if (cn.hutool.core.util.StrUtil.isNotBlank(sb.getStr(f))) filled++;
            }
        }
        return total == 0 ? 0 : (double) filled / total;
    }

    // ---------------- 工具成功率 / 关键词命中率 ----------------

    /** 工具调用成功比例；无轨迹返回 null（不计入汇总） */
    private Double toolSuccess(List<TrajectoryEntry> trajectory) {
        if (trajectory == null || trajectory.isEmpty()) return null;
        int total = 0, ok = 0;
        for (TrajectoryEntry e : trajectory) {
            if (e.getToolName() == null || e.getToolName().isBlank()) continue;
            total++;
            boolean failed = e.getNote() != null && (e.getNote().contains("失败") || e.getNote().contains("error"));
            if (!failed) ok++;
        }
        return total == 0 ? null : (double) ok / total;
    }

    /** 关键词覆盖比例；无期望关键词返回 null（不计入汇总） */
    private Double keywordHit(JSONObject aggregate, EvalCase expect) {
        if (expect == null || expect.getExpect() == null
                || expect.getExpect().getRequiredKeywords() == null
                || expect.getExpect().getRequiredKeywords().isEmpty()) {
            return null;
        }
        String text = aggregate == null ? "" : aggregate.toString();
        List<String> keywords = expect.getExpect().getRequiredKeywords();
        int hit = 0;
        for (String k : keywords) {
            if (k != null && !k.isBlank() && text.contains(k)) hit++;
        }
        return (double) hit / keywords.size();
    }

    // ---------------- 汇总 ----------------

    private EvalReport.Summary summarize(List<SampleResult> samples) {
        EvalReport.Summary sum = new EvalReport.Summary();
        if (samples.isEmpty()) return sum;

        long passed = samples.stream().filter(SampleResult::isPassed).count();
        sum.setArtifactPassRate(round((double) passed / samples.size()));

        long done = samples.stream().filter(s -> "DONE".equals(s.getStatus())).count();
        sum.setSuccessRate(round((double) done / samples.size()));

        double toolAvg = avg(samples.stream().map(SampleResult::getToolSuccess).toList());
        sum.setToolSuccessRate(round(toolAvg));

        double ragAvg = avg(samples.stream().map(SampleResult::getKeywordHit).toList());
        sum.setRagHitRate(round(ragAvg));

        long elapsedSum = samples.stream().mapToLong(SampleResult::getElapsedMs).sum();
        sum.setAvgElapsedMs(elapsedSum / samples.size());
        sum.setTotalTokens(samples.stream().mapToLong(SampleResult::getTokens).sum());
        return sum;
    }

    private double avg(List<Double> values) {
        List<Double> valid = values == null ? List.of() : values.stream().filter(v -> v != null).toList();
        if (valid.isEmpty()) return 0;
        return valid.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private boolean hasItems(JSONArray arr) {
        return arr != null && !arr.isEmpty();
    }

    private JSONObject toAggregate(Object result) {
        if (result == null) return new JSONObject();
        try {
            return JSONUtil.parseObj(JSONUtil.toJsonStr(result));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
