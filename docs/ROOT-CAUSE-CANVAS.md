# 编排画布无输出 / 节点点击无效 —— 根因分析

> 对照三张参考图：① 原始模型产物卡片；② 目标节点连线画布；③ 当前项目现状（创作流线性步骤条 + 三栏空态看板）。
> 本轮结论为**根因定位**，尚未进入重做。工程根：`D:\workplace\videogenagent`，前端 `web/src/App.vue`。

## 一、结论速览

| 现象 | 根因归类 | 严重度 |
| --- | --- | --- |
| 编排画布三栏一直「0 集 · 0 角色 · 0 镜」等待态 | 后端中间态产物不回传 + 前端刷新不回填 | P1 |
| 创作流节点点击没反应 | 点击只做选中/滚动，不取数、无详情层 | P1 |
| 与目标节点连线画布差距 | 三栏卡片而非节点图，无连线/模型名/批量操作 | P2 |
| 分镜文案标签重复 | 模型吐出「场景：/画面：/对话：」前缀，前端再套一层 | P2 |

已排除：**前后端字段名错位**。实测一个 DONE 任务聚合结果为 `1 集 / 1 角色 / 5 镜`，字段层级与前端取值完全对齐（见第四节）。

## 二、画布空态的根因

### 根因 1：后端只在 DONE 时一次性回填产物（主因）

`videogenagent-workflow/.../agent/AgentRunner.java`

- 第 121–122 行：聚合结果 `result` 仅在流程最后 `DONE` 时才 `contentClient.aggregate(projectId).getData()` 塞入任务。
- 前面各阶段 `taskService.update(taskId, "DECOMPOSING"/"DESIGNING"/..., null)` 传入的 `result` 都是 `null`。

`task/TaskService.java`

- 第 40–48 行 `update(...)`：`task.setResult(result)` **直接覆盖**，传入 `null` 会把已有 result 清成 null。

结果：任务进行中（截图停在「角色设计中 48%」）前端轮询拿到的 `task.result` 恒为 `null`，派生数据 `episodes / characters / storyboards` 全空 → 三栏空态。**已经落库的剧本、角色没有被中途回传。**

### 根因 2：前端刷新/重开不加载历史任务（次因）

`web/src/App.vue`

- 第 46–47 行：`task = ref(null)`、`result = ref(null)`，初始为空。
- `onMounted` 无任何历史任务拉取逻辑；页面刷新或重开标签后，即使后端 Redis 里 DONE 任务仍在，前端也不会按 taskId 回填，画布恒空。

### 根因 3：非数据缺口（已核验排除）

- 后端聚合 DTO 结构：`project{id,title,synopsis,status}`、`script.episodes[]`、`characters[]`、`storyboards[]`。
- 前端绑定（App.vue 第 82–84 行）：
  - `episodes = result.script.episodes`
  - `characters = result.characters`
  - `storyboards = result.storyboards`
- 路径一致，空态**不是字段名/层级错位**，而是「进行中拿不到 + 刷新不回填」。

## 三、节点点击无效的根因

### 根因 4：点击只改选中态，不取数、无详情层

`web/src/App.vue` 第 154–161 行 `pickStage(i)`：

1. 写 `selectedStage = i`；
2. 按 `STAGE_COL` 映射 `scrollIntoView` 滚动到对应栏目。

没有按阶段加载/切换详情数据，也没有打开详情抽屉或弹窗。`stageDetail`（第 98–128 行）仍来自同一个空 `result`，选中态只影响顶部标题、进度条和栏目 `active` 高亮；`result` 为空时 `rows / shots` 全空，画面看不出变化 → 体感「点了没反应」。

### 根因 5：目标图的「节点详情」交互层不存在

参考图点击「详情」应展开该节点的创作流/产物明细；当前前端只有「线性步骤条 + 三栏看板」两层，没有节点详情抽屉/弹窗，属于交互层缺失。

## 四、与目标节点连线画布的结构性差距

| 目标图要素 | 当前实现 | 差距 |
| --- | --- | --- |
| 节点卡片 + 箭头连线（剧集解构→分镜、角色→分镜） | 三栏 CSS 卡片，无坐标布局、无连线 | 项目曾移除 `@vue-flow/core`，现无节点图/连线渲染能力 |
| 节点卡底部模型名（`deepseek-chat v`） | 前端未展示模型名；后端产物也未回传模型名字段 | 缺模型标识贯通 |
| 底部批量操作按钮（批量分镜 / 批量出图 / 批量视频） | 无按钮；后端无对应动作/工具入口 | 缺批量操作层 |
| 分集卡：结尾悬念/冲突/钩子/反转 | 后端 episode 五字段齐全，前端可渲染 | 数据已具备，仅呈现待补 |
| 角色卡：人物小传/正面/侧面/背面/服饰/配色 | 后端 appearance 六面齐全，前端已绑 | 数据已具备，仅呈现待补 |
| 分镜卡：场景/角色/画面/台词/音效 + 景别·时长·道具 | 后端字段齐全，前端已绑 | 数据已具备，文案清洗待补 |

### 实测已落库样例（task 580b…，DONE）

分集：`title / hook / conflict / cliffhanger / reversal` 齐全。
角色：`name / profile / appearance{front,side,body,back,outfit,color}` 齐全。
分镜：`episodeNo,seq,scene,role,prompt,action,emotion,prop,dialogue,sound,shotType,duration,imageUrl,videoUrl,status` 齐全。

## 五、修复方向（待确认后实施）

1. **后端增量回传产物**
   - 每阶段落库后，按 `projectId` 实时 `aggregate` 回填任务；或前端轮询时后端单独走聚合接口，不再只依赖 `task.result`。
   - `TaskService.update` 在 `result == null` 时保留已有 result，不要被 null 覆盖。

2. **前端历史回填 + 节点联动**
   - `onMounted` 从 URL 参数 / 本地记忆恢复最近 `taskId` 并拉取任务。
   - 节点点击联动高亮对应栏目并展示该阶段产物；补一个节点详情抽屉，承载目标图的「详情 → 创作流」。

3. **节点图画布**
   - 恢复节点图布局（Vue Flow 或自绘 SVG 连线），节点卡带模型名与批量操作占位；连线表达「剧集解构/角色 → 分镜」的依赖关系。

4. **分镜文本清洗**
   - 剥掉模型吐出的 `场景：/画面：/对话：/音效：/道具：/表情：` 等冗余前缀，避免与前端标签重复。

## 六、关键代码位置索引

- 前端主文件：`web/src/App.vue`（状态 46–49；派生 82–95；点击 154–161；轮询 185–202；看板模板 427–509）
- 前端接口：`web/src/api/index.js`
- 后端编排：`workflow/agent/AgentRunner.java`（result 一次性回填 121–122）
- 任务存储：`workflow/task/TaskService.java`（update 覆盖 result 40–48）
- 后端聚合：`content/service/ContentService.java`（getAggregate 46–67）

## 七、本轮修复落地情况（已端到端验证）

### 已修复

1. **后端增量回填产物（根因 1）**
   - `TaskService.update`：`result == null` 时保留已有聚合结果，不再被中间阶段清空。
   - `WorkflowController.task()`：任务已绑定 `projectId` 时，查询时实时 `aggregate` 回填 `result`，进行中也能逐步拿到已落库产物；聚合异常降级保留已有结果。
   - `AgentRunner`：创建项目后 `bindProject(taskId, projectId)`，供查询回填。

2. **前端历史任务回填（根因 2）**
   - `onMounted` 从 `localStorage` 恢复最近 `taskId` 并拉取任务；进行中继续轮询，DONE/FAILED 停止。
   - 提交成功后写入最近 `taskId`。

3. **节点点击联动（根因 4）**
   - 点击节点 → `selectedStage` 切换 → 阶段面板标题/描述跟随，对应栏目 `active` 高亮并滚动定位。
   - 修复两处前端缺陷：`stageDetail` 中 `episodes/characters` 漏 `.value`，点击到对应阶段时渲染抛错导致选中态不更新；模板 `stageDetail.name` 字段名不匹配（应为 `.t`），阶段名不显示。

4. **分镜文本清洗（根因 3 补充）**
   - 前端派生数据统一剥离 `场景：/画面：/对话：/台词：/音效：/道具：/表情：/动作：/角色：/景别：/时长：/正面/侧面/背面/服饰/配色` 等冗余前缀，避免与前端标签重复。

### 验证结果（task 580b…，DONE）

- 编排画布回填：`1 集 · 1 角色 · 5 镜`，三栏字段完整。
- 节点联动：选中「角色设定」→ 标题「已完成 · 角色设定」、栏目 `character` 高亮、描述跟随。
- 前端 `vite build` 通过；后端 workflow 编译打包通过并重启。

### 遗留 P2（下一轮重做，未在本轮实现）

- **节点连线图**：当前仍是三栏 CSS 卡片，无节点坐标布局与箭头连线；需恢复 Vue Flow 或自绘 SVG 连线。
- **模型名标识**：后端产物未回传模型名字段，节点卡底部暂无模型名展示。
- **批量操作按钮**：批量分镜/出图/视频无对应后端动作与前端按钮。
- **节点详情抽屉**：目标图点击「详情」展开独立创作流抽屉，当前复用阶段面板呈现，未做独立抽屉层。
