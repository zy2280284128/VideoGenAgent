package com.videogenagent.asset.provider;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.videogenagent.asset.config.AssetProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.HashMap;
import java.util.Map;

/**
 * 远程视频 Provider：对接文生视频 / 图生视频 HTTP 接口，异步提交 → 轮询任务状态 → 取视频 URL。
 *
 * <p>通用兼容流程：
 * <ol>
 *   <li>POST 提交视频任务，响应取任务 ID（或同步直返视频 URL）；</li>
 *   <li>有任务 ID 时轮询任务状态接口，直到 succeeded 取视频 URL；</li>
 *   <li>未配置基址、鉴权失败、解析不到视频或轮询超时，降级返回关键帧图占位。</li>
 * </ol>
 * 不同厂商字段名略有差异，取值键按通用约定（taskId/id、status、videoUrl/url）适配；
 * 接入具体厂商时按其文档调整取值路径即可。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteVideoAssetProvider implements AssetProvider {

    private final AssetProperties props;
    private final RestClient.Builder restClientBuilder;
    private final PlaceholderAssetProvider placeholder;

    @Override
    public String name() {
        return "remote";
    }

    @Override
    public String generateImage(String prompt, String refName) {
        // 视频 Provider 不承担出图，回退占位
        return placeholder.generateImage(prompt, refName);
    }

    @Override
    public String generateVideo(String imageUrl, String prompt, Integer duration) {
        AssetProperties.Remote remote = props.getRemote();
        if (remote.getVideoBaseUrl() == null || remote.getVideoBaseUrl().isBlank()) {
            log.warn("远程视频未配置 video-base-url，回退关键帧占位");
            return imageUrl;
        }
        try {
            RestClient client = restClientBuilder.build();
            Map<String, Object> body = new HashMap<>();
            body.put("model", blank(remote.getVideoModel(), "text-to-video"));
            body.put("prompt", prompt);
            body.put("duration", duration == null ? 3 : duration);
            if (imageUrl != null && !imageUrl.isBlank()) {
                body.put("imageUrl", imageUrl);
            }

            String submitUrl = imageUrl == null || imageUrl.isBlank()
                    ? remote.getVideoBaseUrl() + "/text-to-video"
                    : remote.getVideoBaseUrl() + "/image-to-video";
            String resp = client.post().uri(submitUrl)
                    .header("Authorization", "Bearer " + remote.getVideoApiKey())
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(JSONUtil.toJsonStr(body))
                    .retrieve().body(String.class);

            JSONObject obj = JSONUtil.parseObj(resp);
            String videoUrl = firstStr(obj, "videoUrl", "url", "video_url");
            if (videoUrl != null && !videoUrl.isBlank()) {
                return videoUrl;
            }
            String taskId = firstStr(obj, "taskId", "id", "task_id");
            if (taskId != null && !taskId.isBlank()) {
                return pollVideoResult(client, remote, taskId, imageUrl);
            }
            return placeholder.generateVideo(imageUrl, prompt, duration);
        } catch (Exception e) {
            log.warn("远程视频失败，回退关键帧占位: {}", e.getMessage());
            return imageUrl;
        }
    }

    /** 轮询视频任务状态，成功取视频 URL；超时/失败回退关键帧 */
    private String pollVideoResult(RestClient client, AssetProperties.Remote remote, String taskId, String fallback) {
        for (int attempt = 1; attempt <= remote.getPollMaxAttempts(); attempt++) {
            try {
                Thread.sleep(remote.getPollIntervalSeconds() * 1000L);
                String resp = client.get().uri(remote.getVideoBaseUrl() + "/tasks/" + taskId)
                        .header("Authorization", "Bearer " + remote.getVideoApiKey())
                        .retrieve().body(String.class);
                JSONObject obj = JSONUtil.parseObj(resp);
                String status = firstStr(obj, "status", "state", "task_status");
                String videoUrl = firstStr(obj, "videoUrl", "url", "video_url");
                if (videoUrl != null && !videoUrl.isBlank()) {
                    log.info("远程视频任务完成 taskId={}", taskId);
                    return videoUrl;
                }
                if (status != null && (status.equalsIgnoreCase("failed") || status.equalsIgnoreCase("error"))) {
                    log.warn("远程视频任务失败 taskId={} status={}", taskId, status);
                    return fallback;
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return fallback;
            } catch (Exception e) {
                log.warn("轮询视频任务异常 taskId={} err={}", taskId, e.getMessage());
            }
        }
        log.warn("远程视频轮询超时 taskId={}，回退关键帧", taskId);
        return fallback;
    }

    private String firstStr(JSONObject obj, String... keys) {
        for (String k : keys) {
            String v = obj.getStr(k);
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private String blank(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v;
    }
}
