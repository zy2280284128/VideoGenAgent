package com.videogenagent.content.controller;

import com.videogenagent.common.api.R;
import com.videogenagent.content.doc.Draft;
import com.videogenagent.content.dto.ContentDtos.*;
import com.videogenagent.content.service.ContentService;
import com.videogenagent.content.service.DraftService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
public class ContentController {

    private final ContentService contentService;
    private final DraftService draftService;

    /** 作品库：全部项目列表（含角色/分镜数） */
    @GetMapping("/projects")
    public R<List<ProjectListItemDTO>> listProjects() {
        return R.ok(contentService.listProjects());
    }

    /** 创建项目 */
    @PostMapping("/project")
    public R<ProjectDTO> createProject(@RequestBody Map<String, Object> body) {
        Integer episodeCount = body.get("episodeCount") == null ? null : Integer.valueOf(String.valueOf(body.get("episodeCount")));
        Integer episodeDuration = body.get("episodeDuration") == null ? null : Integer.valueOf(String.valueOf(body.get("episodeDuration")));
        return R.ok(contentService.createProject(
                String.valueOf(body.get("title")), String.valueOf(body.get("synopsis")),
                episodeCount, episodeDuration));
    }

    /** 聚合查询：项目 + 剧本 + 角色 + 分镜 */
    @GetMapping("/{projectId}")
    public R<AggregateDTO> aggregate(@PathVariable("projectId") Long projectId) {
        return R.ok(contentService.getAggregate(projectId));
    }

    /** 保存剧集解构剧本 */
    @PostMapping("/{projectId}/script")
    public R<Void> saveScript(@PathVariable("projectId") Long projectId, @RequestBody ScriptDTO script) {
        contentService.saveScript(projectId, script);
        return R.ok();
    }

    /** 保存角色三视图 */
    @PostMapping("/{projectId}/characters")
    public R<Void> saveCharacters(@PathVariable("projectId") Long projectId, @RequestBody List<CharacterDTO> characters) {
        contentService.saveCharacters(projectId, characters);
        return R.ok();
    }

    /** 保存分镜列表 */
    @PostMapping("/{projectId}/storyboards")
    public R<Void> saveStoryboards(@PathVariable("projectId") Long projectId, @RequestBody List<StoryboardDTO> storyboards) {
        contentService.saveStoryboards(projectId, storyboards);
        return R.ok();
    }

    /** 回写分镜素材（图 / 视频） */
    @PutMapping("/storyboard/{id}/asset")
    public R<Void> updateAsset(@PathVariable("id") Long id, @RequestBody Map<String, String> body) {
        contentService.updateAsset(id, body.get("imageUrl"), body.get("videoUrl"), body.get("status"));
        return R.ok();
    }

    /** 保存草稿 / 中间产物（MongoDB） */
    @PostMapping("/draft")
    public R<Draft> saveDraft(@RequestBody Map<String, Object> body) {
        return R.ok(draftService.save(
                (String) body.get("projectId"),
                (String) body.get("taskId"),
                (String) body.get("bizType"),
                body.get("payload")));
    }

    /** 按任务查询草稿 */
    @GetMapping("/draft/{taskId}")
    public R<Draft> getDraft(@PathVariable("taskId") String taskId) {
        return R.ok(draftService.byTask(taskId).orElse(null));
    }

    /** 按项目倒序查询草稿列表（AI 原始输出 / 版本化草稿） */
    @GetMapping("/draft/project/{projectId}")
    public R<List<Draft>> listProjectDrafts(@PathVariable("projectId") String projectId) {
        return R.ok(draftService.byProject(projectId));
    }
}
