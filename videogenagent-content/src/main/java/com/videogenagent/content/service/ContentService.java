package com.videogenagent.content.service;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.videogenagent.content.dto.ContentDtos.*;
import com.videogenagent.content.entity.Character;
import com.videogenagent.content.entity.Project;
import com.videogenagent.content.entity.Script;
import com.videogenagent.content.entity.Storyboard;
import com.videogenagent.content.mapper.CharacterMapper;
import com.videogenagent.content.mapper.ProjectMapper;
import com.videogenagent.content.mapper.ScriptMapper;
import com.videogenagent.content.mapper.StoryboardMapper;
import com.videogenagent.common.api.ResultCode;
import com.videogenagent.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ContentService {

    private final ProjectMapper projectMapper;
    private final ScriptMapper scriptMapper;
    private final CharacterMapper characterMapper;
    private final StoryboardMapper storyboardMapper;

    // ---------------- 项目 ----------------

    public ProjectDTO createProject(String title, String synopsis, Integer episodeCount, Integer episodeDuration) {
        Project p = new Project();
        p.setTitle(title);
        p.setSynopsis(synopsis);
        p.setStatus("DRAFT");
        p.setEpisodeCount(episodeCount == null || episodeCount < 1 ? 1 : episodeCount);
        p.setEpisodeDuration(episodeDuration == null || episodeDuration < 1 ? 10 : episodeDuration);
        p.setCreatedAt(LocalDateTime.now());
        p.setUpdatedAt(LocalDateTime.now());
        projectMapper.insert(p);
        return toProjectDto(p);
    }

    /** 作品库：按创建时间倒序返回全部项目，附角色数与分镜数 */
    public List<ProjectListItemDTO> listProjects() {
        List<Project> projects = projectMapper.selectList(
                new LambdaQueryWrapper<Project>().orderByDesc(Project::getId));
        List<ProjectListItemDTO> list = new java.util.ArrayList<>();
        for (Project p : projects) {
            ProjectListItemDTO item = new ProjectListItemDTO();
            item.setId(p.getId());
            item.setTitle(p.getTitle());
            item.setSynopsis(p.getSynopsis());
            item.setStatus(p.getStatus());
            item.setEpisodeCount(p.getEpisodeCount());
            item.setEpisodeDuration(p.getEpisodeDuration());
            item.setCreatedAt(p.getCreatedAt() == null ? null : p.getCreatedAt().toString());
            item.setCharacterCount(Math.toIntExact(characterMapper.selectCount(
                    new LambdaQueryWrapper<Character>().eq(Character::getProjectId, p.getId()))));
            item.setStoryboardCount(Math.toIntExact(storyboardMapper.selectCount(
                    new LambdaQueryWrapper<Storyboard>().eq(Storyboard::getProjectId, p.getId()))));
            list.add(item);
        }
        return list;
    }

    public AggregateDTO getAggregate(Long projectId) {
        Project p = projectMapper.selectById(projectId);
        if (p == null) {
            throw new BizException(ResultCode.NOT_FOUND, "项目不存在: " + projectId);
        }
        AggregateDTO agg = new AggregateDTO();
        agg.setProject(toProjectDto(p));

        Script script = scriptMapper.selectOne(
                new LambdaQueryWrapper<Script>().eq(Script::getProjectId, projectId).last("limit 1"));
        agg.setScript(script == null ? null : toScriptDto(script));

        List<Character> characters = characterMapper.selectList(
                new LambdaQueryWrapper<Character>().eq(Character::getProjectId, projectId));
        agg.setCharacters(characters.stream().map(this::toCharacterDto).toList());

        List<Storyboard> boards = storyboardMapper.selectList(
                new LambdaQueryWrapper<Storyboard>().eq(Storyboard::getProjectId, projectId)
                        .orderByAsc(Storyboard::getEpisodeNo).orderByAsc(Storyboard::getSeq));
        agg.setStoryboards(boards.stream().map(this::toStoryboardDto).toList());
        return agg;
    }

    // ---------------- 剧本 ----------------

    @Transactional
    public void saveScript(Long projectId, ScriptDTO dto) {
        Script exist = scriptMapper.selectOne(
                new LambdaQueryWrapper<Script>().eq(Script::getProjectId, projectId).last("limit 1"));
        Script script = exist == null ? new Script() : exist;
        script.setProjectId(projectId);
        script.setEpisodesJson(JSONUtil.toJsonStr(dto.getEpisodes()));
        script.setStatus("DECOMPOSED");
        if (exist == null) {
            script.setCreatedAt(LocalDateTime.now());
            scriptMapper.insert(script);
        } else {
            scriptMapper.updateById(script);
        }
        Project p = projectMapper.selectById(projectId);
        if (p != null) {
            p.setStatus("DECOMPOSED");
            p.setUpdatedAt(LocalDateTime.now());
            projectMapper.updateById(p);
        }
    }

    // ---------------- 角色 ----------------

    @Transactional
    public void saveCharacters(Long projectId, List<CharacterDTO> list) {
        characterMapper.delete(new LambdaQueryWrapper<Character>().eq(Character::getProjectId, projectId));
        for (CharacterDTO dto : list) {
            Character c = new Character();
            c.setProjectId(projectId);
            c.setName(dto.getName());
            c.setProfile(dto.getProfile());
            c.setAppearanceJson(JSONUtil.toJsonStr(dto.getAppearance()));
            c.setConsistencyRef(dto.getConsistencyRef());
            c.setCreatedAt(LocalDateTime.now());
            characterMapper.insert(c);
        }
    }

    // ---------------- 分镜 ----------------

    @Transactional
    public void saveStoryboards(Long projectId, List<StoryboardDTO> list) {
        storyboardMapper.delete(new LambdaQueryWrapper<Storyboard>().eq(Storyboard::getProjectId, projectId));
        for (StoryboardDTO dto : list) {
            Storyboard s = new Storyboard();
            s.setProjectId(projectId);
            s.setEpisodeNo(dto.getEpisodeNo());
            s.setSeq(dto.getSeq());
            s.setScene(dto.getScene());
            s.setRole(dto.getRole());
            s.setPrompt(dto.getPrompt());
            s.setAction(dto.getAction());
            s.setEmotion(dto.getEmotion());
            s.setProp(dto.getProp());
            s.setDialogue(dto.getDialogue());
            s.setSound(dto.getSound());
            s.setShotType(dto.getShotType());
            s.setDuration(dto.getDuration());
            s.setImageUrl(dto.getImageUrl());
            s.setVideoUrl(dto.getVideoUrl());
            s.setStatus(dto.getStatus() == null ? "PENDING" : dto.getStatus());
            s.setCreatedAt(LocalDateTime.now());
            storyboardMapper.insert(s);
        }
        Project p = projectMapper.selectById(projectId);
        if (p != null) {
            p.setStatus("STORYBOARDED");
            p.setUpdatedAt(LocalDateTime.now());
            projectMapper.updateById(p);
        }
    }

    public void updateAsset(Long storyboardId, String imageUrl, String videoUrl, String status) {
        Storyboard s = storyboardMapper.selectById(storyboardId);
        if (s == null) {
            throw new BizException(ResultCode.NOT_FOUND, "分镜不存在: " + storyboardId);
        }
        if (imageUrl != null) s.setImageUrl(imageUrl);
        if (videoUrl != null) s.setVideoUrl(videoUrl);
        if (status != null) s.setStatus(status);
        storyboardMapper.updateById(s);
    }

    // ---------------- 转换 ----------------

    private ProjectDTO toProjectDto(Project p) {
        ProjectDTO d = new ProjectDTO();
        BeanUtil.copyProperties(p, d);
        return d;
    }

    private ScriptDTO toScriptDto(Script s) {
        ScriptDTO d = new ScriptDTO();
        if (s.getEpisodesJson() != null && !s.getEpisodesJson().isBlank()) {
            d.setEpisodes(JSONUtil.toList(s.getEpisodesJson(), EpisodeDTO.class));
        }
        return d;
    }

    private CharacterDTO toCharacterDto(Character c) {
        CharacterDTO d = new CharacterDTO();
        d.setId(c.getId());
        d.setName(c.getName());
        d.setProfile(c.getProfile());
        d.setConsistencyRef(c.getConsistencyRef());
        if (c.getAppearanceJson() != null && !c.getAppearanceJson().isBlank()) {
            d.setAppearance(JSONUtil.toBean(c.getAppearanceJson(), AppearanceDTO.class));
        }
        return d;
    }

    private StoryboardDTO toStoryboardDto(Storyboard s) {
        StoryboardDTO d = new StoryboardDTO();
        BeanUtil.copyProperties(s, d);
        return d;
    }
}
