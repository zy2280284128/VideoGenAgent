package com.videogenagent.llm.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.videogenagent.llm.dto.ChatResult;
import com.videogenagent.llm.dto.LlmResponse;
import com.videogenagent.llm.dto.LlmUsage;
import com.videogenagent.llm.dto.LlmDtos.*;
import com.videogenagent.llm.prompt.PromptTemplate;
import com.videogenagent.llm.provider.LlmProvider;
import com.videogenagent.llm.provider.Message;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 编剧结构化任务：剧集解构 / 角色设计 / 分镜规划。
 *
 * <p>关键应用点：
 * <ul>
 *   <li>Prompt 模板化：系统提示词与变量分离，支持 few-shot 示例挂载；</li>
 *   <li>结构化输出：约束模型只输出 JSON，适配层容错解析；</li>
 *   <li>完整性校验（Reflection）：校验必填字段，不合格回退占位并记录反思原因；</li>
 *   <li>用量回传：每次调用的 token / 耗时随响应返回，供上层成本观测。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmService {

    private final LlmProvider provider;
    private final ModelUsageRecorder usageRecorder;

    // ---------------- 剧集解构 ----------------

    public LlmResponse<DecomposeResult> decompose(String synopsis, String context, Integer episodeCount) {
        int count = episodeCount == null || episodeCount < 1 ? 1 : episodeCount;
        PromptTemplate tpl = PromptTemplate.builder()
                .name("decompose")
                .systemTemplate("""
                        你是短剧编剧策划。根据一句话梗概拆解为恰好 %d 集短剧大纲，集数必须等于该数量。
                        只输出 JSON，格式：{"episodes":[{"title":"第1集","hook":"开场钩子","conflict":"核心冲突","cliffhanger":"结尾悬念","reversal":"剧情反转"}]}。
                        不要输出思考过程，不要输出 JSON 以外的文字。""".formatted(count))
                .build();
        List<Message> messages = tpl.buildMessages(Map.of());
        messages.add(Message.user(buildUserPrompt(synopsis, context)));

        ChatResult result = safeChat(messages, false);
        DecomposeResult parsed = parse(result.getContent(), DecomposeResult.class);
        if (parsed == null || parsed.getEpisodes() == null || parsed.getEpisodes().isEmpty()) {
            log.warn("剧集解构校验不通过，回退占位结构；原始输出: {}", StrUtil.subPre(result.getContent(), 500));
            parsed = mockDecompose(synopsis);
        }
        parsed.setEpisodes(adjustEpisodes(parsed.getEpisodes(), count));
        return LlmResponse.of(parsed, result.getUsage());
    }

    // ---------------- 角色设计 ----------------

    public LlmResponse<List<CharacterDesign>> designCharacters(String synopsis, String context) {
        PromptTemplate tpl = PromptTemplate.builder()
                .name("characters")
                .systemTemplate("""
                        你是角色设定师。根据梗概设计主要角色（2-3 个）。
                        只输出 JSON：{"characters":[{"name":"角色名","profile":"人物小传",
                        "appearance":{"front":"正面外貌","side":"侧面外貌","body":"体型体态","back":"背面外貌","outfit":"服饰造型","color":"配色方案"}}]}。
                        不要输出思考过程，不要输出 JSON 以外的文字。""")
                .build();
        List<Message> messages = tpl.buildMessages(Map.of());
        messages.add(Message.user(buildUserPrompt(synopsis, context)));

        ChatResult result = safeChat(messages, false);
        List<CharacterDesign> list = parseCharacters(result.getContent());
        if (list.isEmpty()) {
            log.warn("角色设计校验不通过，回退占位；原始输出: {}", StrUtil.subPre(result.getContent(), 500));
            list = mockCharacters(synopsis);
        }
        return LlmResponse.of(list, result.getUsage());
    }

    // ---------------- 分镜规划 ----------------

    public LlmResponse<List<StoryboardPlan>> planStoryboard(DecomposeResult decompose, List<CharacterDesign> characters, String context,
                                                            Integer episodeCount, Integer episodeDuration) {
        int count = episodeCount == null || episodeCount < 1 ? 1 : episodeCount;
        int duration = episodeDuration == null || episodeDuration < 1 ? 10 : episodeDuration;
        PromptTemplate tpl = PromptTemplate.builder()
                .name("storyboard")
                .systemTemplate("""
                        你是分镜师。根据剧集大纲与角色设计，共 %d 集，每集时长 %d 秒；把每集拆成若干连贯镜头，覆盖开场、发展、收尾，
                        每集镜头时长之和应等于 %d 秒。
                        只输出一个 JSON 对象，不要输出思考过程或 JSON 以外的文字：
                        {"storyboards":[{"episodeNo":1,"seq":1,"scene":"场景","role":"出场角色",
                        "prompt":"画面提示词","action":"动作","emotion":"表情","prop":"道具",
                        "dialogue":"台词","sound":"音效","shotType":"景别(全景/中景/近景/特写)","duration":"时长如3s"}]}。
                        要求：episodeNo 从 1 到 %d；每集 seq 从 1 递增；每个镜头都要有画面 prompt；景别从全景/中景/近景/特写中选一个；时长用 Ns 写法，单镜时长按每集 %d 秒在镜头间分配。""".formatted(count, duration, duration, count, duration))
                .build();
        String user = "梗概大纲：" + JSONUtil.toJsonStr(decompose) + "\n角色：" + JSONUtil.toJsonStr(characters);
        if (context != null && !context.isBlank()) {
            user += "\n\n参考资料（仅在与画面/角色相关时参考，不得照搬）：\n" + context;
        }
        List<Message> messages = tpl.buildMessages(Map.of());
        messages.add(Message.user(user));

        ChatResult result = safeChat(messages, false);
        List<StoryboardPlan> list = parseStoryboards(result.getContent());
        if (list.isEmpty()) {
            log.warn("分镜规划校验不通过，回退占位；原始输出: {}", StrUtil.subPre(result.getContent(), 500));
            list = mockStoryboards(decompose);
        }
        list = adjustStoryboards(list, count, duration);
        return LlmResponse.of(list, result.getUsage());
    }

    // ---------------- 通用对话（Agent 决策 / 多轮记忆） ----------------

    /**
     * 通用对话补全：不绑定编剧结构化任务，供 Agent ReAct 循环做下一步工具决策、
     * 以及多轮对话上下文拼接使用。异常降级为空内容，不阻断上层链路。
     */
    public LlmResponse<ChatResult> chat(List<Message> messages, boolean deep) {
        ChatResult result = safeChat(messages, deep);
        return LlmResponse.of(result, result.getUsage());
    }

    // ---------------- 向量化 ----------------

    public List<List<Double>> embed(List<String> texts) {
        return provider.embed(texts);
    }

    /**
     * 拼装编剧 user 消息：梗概 + RAG 召回的参考资料（grounding）。
     * 无召回时只返回梗概，行为与未接入知识库一致。
     */
    private String buildUserPrompt(String synopsis, String context) {
        if (context == null || context.isBlank()) {
            return synopsis;
        }
        return synopsis + "\n\n参考资料（仅在与故事相关时参考，不得照搬，不得虚构资料之外的信息）：\n" + context;
    }

    /**
     * 安全调用模型：连接失败 / 超时 / 响应解析异常时，返回空内容走下游占位兜底，
     * 避免单个外部依赖不可用导致整条编排链路 500。
     */
    private ChatResult safeChat(List<Message> messages, boolean deep) {
        try {
            ChatResult result = provider.chat(messages, deep);
            usageRecorder.record(result.getUsage(), true);
            return result;
        } catch (Exception ex) {
            log.error("模型调用失败，已降级为占位内容: {}", ex.getMessage());
            LlmUsage zero = LlmUsage.zero("offline-fallback");
            usageRecorder.record(zero, false);
            return ChatResult.of("", zero);
        }
    }

    // ---------------- JSON 解析与兜底 ----------------

    /** 去掉模型常夹带的 ```json ... ``` 代码围栏 */
    private String stripFence(String text) {
        if (text == null) return "";
        String t = text.trim();
        t = t.replaceAll("(?s)^```(json)?\\s*", "").replaceAll("(?s)\\s*```$", "");
        return t.trim();
    }

    private <T> T parse(String text, Class<T> clazz) {
        try {
            text = stripFence(text);
            int s = text.indexOf('{');
            int e = text.lastIndexOf('}');
            if (s < 0 || e <= s) return null;
            return JSONUtil.toBean(text.substring(s, e + 1), clazz);
        } catch (Exception ex) {
            return null;
        }
    }

    private List<CharacterDesign> parseCharacters(String text) {
        try {
            text = stripFence(text);
            int s = text.indexOf('{');
            int e = text.lastIndexOf('}');
            if (s < 0 || e <= s) return List.of();
            JSONObject obj = JSONUtil.parseObj(text.substring(s, e + 1));
            JSONArray arr = obj.getJSONArray("characters");
            List<CharacterDesign> list = new ArrayList<>();
            if (arr == null) return list;
            for (Object o : arr) {
                JSONObject c = JSONUtil.parseObj(o);
                CharacterDesign cd = new CharacterDesign();
                cd.setName(c.getStr("name"));
                cd.setProfile(c.getStr("profile"));
                AppearancePlan ap = new AppearancePlan();
                Object appearance = c.getObj("appearance");
                if (appearance instanceof JSONObject apObj) {
                    ap.setFront(apObj.getStr("front"));
                    ap.setSide(apObj.getStr("side"));
                    ap.setBody(apObj.getStr("body"));
                    ap.setBack(apObj.getStr("back"));
                    ap.setOutfit(apObj.getStr("outfit"));
                    ap.setColor(apObj.getStr("color"));
                } else if (appearance != null && StrUtil.isNotBlank(appearance.toString())) {
                    ap.setFront(appearance.toString());
                }
                // 字段平铺兜底：side/body 直接挂在角色层级时补回 appearance
                if (StrUtil.isBlank(ap.getSide())) ap.setSide(c.getStr("side"));
                if (StrUtil.isBlank(ap.getBody())) ap.setBody(c.getStr("body"));
                if (StrUtil.isBlank(ap.getBack())) ap.setBack(c.getStr("back"));
                if (StrUtil.isBlank(ap.getOutfit())) ap.setOutfit(c.getStr("outfit"));
                if (StrUtil.isBlank(ap.getColor())) ap.setColor(c.getStr("color"));
                cd.setAppearance(ap);
                list.add(cd);
            }
            return list;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /** 分镜容器键名兼容：模型可能用 storyboards / shots / beats / list 等 */
    private static final String[] SB_CONTAINER_KEYS =
            {"storyboards", "shots", "beats", "storyboard", "list", "items", "frames"};

    private List<StoryboardPlan> parseStoryboards(String text) {
        JSONArray arr = extractStoryboardArray(text);
        List<StoryboardPlan> list = new ArrayList<>();
        if (arr == null) return list;
        for (Object o : arr) {
            JSONObject sb;
            try {
                sb = JSONUtil.parseObj(o);
            } catch (Exception ex) {
                continue; // 单镜解析失败跳过，不拖累整批
            }
            StoryboardPlan p = new StoryboardPlan();
            Integer ep = aliasInt(sb, "episodeNo", "episode", "集号", "集");
            p.setEpisodeNo(ep == null ? 1 : ep);
            Integer seq = aliasInt(sb, "seq", "seqNo", "shotNo", "shotIndex", "镜号", "镜头号");
            p.setSeq(seq == null ? list.size() + 1 : seq);
            p.setScene(aliasStr(sb, "scene", "location", "place", "场景", "地点"));
            p.setRole(aliasStr(sb, "role", "roles", "character", "characters", "角色", "人物", "出场角色"));
            String prompt = aliasStr(sb, "prompt", "desc", "description", "picture", "画面", "画面提示词", "描述", "镜头画面");
            String action = aliasStr(sb, "action", "actions", "动作", "动作表情");
            String emotion = aliasStr(sb, "emotion", "expression", "表情", "情绪");
            // 画面为空时用动作/表情兜底，仍为空则丢弃该镜
            if (StrUtil.isBlank(prompt)) prompt = StrUtil.isBlank(action) ? emotion : action;
            if (StrUtil.isBlank(prompt)) continue;
            p.setPrompt(prompt);
            p.setAction(action);
            p.setEmotion(emotion);
            p.setProp(aliasStr(sb, "prop", "propName", "item", "props", "道具", "物品"));
            p.setDialogue(aliasStr(sb, "dialogue", "line", "lines", "speech", "台词", "对白"));
            p.setSound(aliasStr(sb, "sound", "sfx", "soundEffect", "音效", "声音", "环境音"));
            p.setShotType(normalizeShotType(aliasStr(sb, "shotType", "shot", "type", "framing", "景别", "镜头景别")));
            p.setDuration(StrUtil.blankToDefault(aliasStr(sb, "duration", "time", "length", "dur", "时长", "长度"), "3s"));
            list.add(p);
        }
        return list;
    }

    /** 从模型输出中尽力提取分镜数组：对象根取容器键，数组根直接用，夹杂文字时按括号配平抽取 */
    private JSONArray extractStoryboardArray(String text) {
        String t = cleanJson(text);
        if (t.isBlank()) return null;
        Object parsed = safeParse(t);
        JSONArray arr = asContainerArray(parsed);
        if (arr != null && !arr.isEmpty()) return arr;

        String arrSeg = bracketSegment(t, '[', ']');
        if (arrSeg != null) {
            arr = safeParseArray(arrSeg);
            if (arr != null && !arr.isEmpty()) return arr;
        }
        String objSeg = bracketSegment(t, '{', '}');
        if (objSeg != null) {
            arr = asContainerArray(safeParse(objSeg));
            if (arr != null && !arr.isEmpty()) return arr;
        }
        return null;
    }

    private JSONArray asContainerArray(Object parsed) {
        if (parsed instanceof JSONArray ja) return ja;
        if (parsed instanceof JSONObject jo) {
            for (String key : SB_CONTAINER_KEYS) {
                JSONArray a = jo.getJSONArray(key);
                if (a != null && !a.isEmpty()) return a;
            }
        }
        return null;
    }

    /** 清洗：剥代码围栏、去除残留围栏块、去掉对象/数组尾逗号 */
    private String cleanJson(String text) {
        if (text == null) return "";
        String t = stripFence(text);
        t = t.replaceAll("(?s)```.*?```", "");
        t = t.replaceAll(",\\s*]", "]").replaceAll(",\\s*}", "}");
        return t.trim();
    }

    /** 按括号配平抽取第一个完整片段，避免嵌套被截断 */
    private String bracketSegment(String text, char open, char close) {
        int start = text.indexOf(open);
        if (start < 0) return null;
        int depth = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == open) depth++;
            else if (c == close) {
                depth--;
                if (depth == 0) return text.substring(start, i + 1);
            }
        }
        return null;
    }

    private Object safeParse(String text) {
        try {
            return JSONUtil.parse(text);
        } catch (Exception ex) {
            return null;
        }
    }

    private JSONArray safeParseArray(String text) {
        try {
            return JSONUtil.parseArray(text);
        } catch (Exception ex) {
            return null;
        }
    }

    private String aliasStr(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.getStr(k);
            if (StrUtil.isNotBlank(v)) return v.trim();
        }
        return "";
    }

    private Integer aliasInt(JSONObject o, String... keys) {
        for (String k : keys) {
            Integer v = o.getInt(k);
            if (v != null) return v;
        }
        return null;
    }

    /** 景别若被模型填成多个（全景、中景…），只取第一个标准景别 */
    private String normalizeShotType(String s) {
        if (StrUtil.isBlank(s)) return "中景";
        String first = s.split("[、,/\\s]")[0].trim();
        return StrUtil.isBlank(first) ? "中景" : first;
    }

    private DecomposeResult mockDecompose(String synopsis) {
        EpisodePlan ep = new EpisodePlan();
        ep.setTitle("第1集");
        ep.setHook("清晨，主角登场，矛盾一触即发。");
        ep.setConflict("双方争夺地盘，互不相让。");
        ep.setCliffhanger("对峙僵住，门外传来第三个人的脚步声。");
        ep.setReversal("看似敌意的对手，其实是来送结盟的信物。");
        DecomposeResult r = new DecomposeResult();
        r.setEpisodes(List.of(ep));
        return r;
    }

    private List<CharacterDesign> mockCharacters(String synopsis) {
        AppearancePlan ap = new AppearancePlan();
        ap.setFront("圆脸，大眼睛，毛色柔和");
        ap.setSide("耳朵竖起，身形圆润");
        ap.setBody("矮胖短小，尾巴蓬松");
        ap.setBack("背部圆润，尾巴翘起");
        ap.setOutfit("简洁短褂，腰间系带");
        ap.setColor("暖橘 + 奶白点缀");
        CharacterDesign c = new CharacterDesign();
        c.setName("主角");
        c.setProfile("性格外向，好胜心强，遇事爱冲在前面。");
        c.setAppearance(ap);
        return List.of(c);
    }

    private List<StoryboardPlan> mockStoryboards(DecomposeResult decompose) {
        int ep = 1;
        String[][] rows = {
                {"清晨户外小院", "主角", "清晨户外，主角登场，光线柔和，卡通萌系风格", "向前迈步，探头张望", "好奇", "无", "先开口打招呼，试探对方来意", "清晨鸟鸣，脚步声", "全景", "3s"},
                {"擂台中央", "主角 · 对手", "两人在擂台中央对峙，气氛紧张，镜头推进", "对峙站立，互相打量", "紧张", "擂台护栏", "你先出招还是我先？", "观众低语，风声", "中景", "3s"},
                {"擂台边缘", "主角", "收尾定格，阳光洒在角色身上，表情缓和", "转身挥手，露出笑意", "释然", "无", "今天算平手，明天再比。", "轻快配乐收尾", "近景", "4s"}
        };
        List<StoryboardPlan> list = new ArrayList<>();
        for (int i = 0; i < rows.length; i++) {
            String[] r = rows[i];
            StoryboardPlan p = new StoryboardPlan();
            p.setEpisodeNo(ep);
            p.setSeq(i + 1);
            p.setScene(r[0]);
            p.setRole(r[1]);
            p.setPrompt(r[2]);
            p.setAction(r[3]);
            p.setEmotion(r[4]);
            p.setProp(r[5]);
            p.setDialogue(r[6]);
            p.setSound(r[7]);
            p.setShotType(r[8]);
            p.setDuration(r[9]);
            list.add(p);
        }
        return list;
    }

    // ---------------- 设定强制校准 ----------------

    /** 校准剧集数量到设定集数：多余裁剪，不足补齐（复制末集），并修正集标题 */
    private List<EpisodePlan> adjustEpisodes(List<EpisodePlan> episodes, int count) {
        List<EpisodePlan> base = episodes == null ? new ArrayList<>() : new ArrayList<>(episodes);
        if (base.isEmpty()) {
            EpisodePlan placeholder = new EpisodePlan();
            placeholder.setTitle("第1集");
            placeholder.setHook("开场钩子，主角登场。");
            placeholder.setConflict("核心冲突初步显现。");
            placeholder.setCliffhanger("结尾留下悬念。");
            placeholder.setReversal("剧情出现一次反转。");
            base.add(placeholder);
        }
        List<EpisodePlan> adjusted = new ArrayList<>();
        for (int k = 1; k <= count; k++) {
            EpisodePlan src = base.get(Math.min(k - 1, base.size() - 1));
            EpisodePlan ep = new EpisodePlan();
            ep.setTitle("第" + k + "集");
            ep.setHook(src.getHook());
            ep.setConflict(src.getConflict());
            ep.setCliffhanger(src.getCliffhanger());
            ep.setReversal(src.getReversal());
            adjusted.add(ep);
        }
        return adjusted;
    }

    /**
     * 校准分镜到设定集数与每集时长：
     * 集数对齐 1..count（越界归位、缺集补占位）；每集镜头时长归一到 episodeDuration 秒，集内重新编号 seq。
     */
    private List<StoryboardPlan> adjustStoryboards(List<StoryboardPlan> list, int count, int episodeDuration) {
        Map<Integer, List<StoryboardPlan>> groups = new LinkedHashMap<>();
        for (StoryboardPlan p : list) {
            Integer ep = p.getEpisodeNo();
            if (ep == null || ep < 1) ep = 1;
            if (ep > count) ep = count;
            groups.computeIfAbsent(ep, k -> new ArrayList<>()).add(p);
        }
        // 取一个已有镜头作为缺集补齐模板
        StoryboardPlan template = groups.values().stream().flatMap(List::stream).findFirst().orElse(null);

        List<StoryboardPlan> adjusted = new ArrayList<>();
        for (int k = 1; k <= count; k++) {
            List<StoryboardPlan> shots = groups.get(k);
            if (shots == null || shots.isEmpty()) {
                shots = new ArrayList<>();
                if (template != null) {
                    StoryboardPlan copy = copyShot(template);
                    copy.setEpisodeNo(k);
                    copy.setScene("第" + k + "集 · 场景");
                    shots.add(copy);
                } else {
                    StoryboardPlan fallback = new StoryboardPlan();
                    fallback.setEpisodeNo(k);
                    fallback.setScene("第" + k + "集 · 场景");
                    fallback.setPrompt("第" + k + "集画面");
                    fallback.setShotType("中景");
                    shots.add(fallback);
                }
            }
            // 集内重新编号 seq，并把镜头时长归一到 episodeDuration 秒
            int n = shots.size();
            int base = episodeDuration / n;
            int rem = episodeDuration % n;
            for (int i = 0; i < n; i++) {
                StoryboardPlan s = shots.get(i);
                s.setEpisodeNo(k);
                s.setSeq(i + 1);
                int sec = base + (i < rem ? 1 : 0);
                s.setDuration(sec + "s");
                adjusted.add(s);
            }
        }
        adjusted.sort(Comparator.comparingInt(StoryboardPlan::getEpisodeNo).thenComparingInt(StoryboardPlan::getSeq));
        return adjusted;
    }

    private StoryboardPlan copyShot(StoryboardPlan src) {
        StoryboardPlan c = new StoryboardPlan();
        c.setScene(src.getScene());
        c.setRole(src.getRole());
        c.setPrompt(src.getPrompt());
        c.setAction(src.getAction());
        c.setEmotion(src.getEmotion());
        c.setProp(src.getProp());
        c.setDialogue(src.getDialogue());
        c.setSound(src.getSound());
        c.setShotType(src.getShotType());
        return c;
    }
}
