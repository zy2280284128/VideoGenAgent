package com.videogenagent.asset.provider;

import cn.hutool.core.util.IdUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.videogenagent.asset.config.AssetProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Map;

/**
 * 远程文生图 Provider：对接 OpenAI 兼容的 {@code /images/generations} 接口，
 * 可对接通义万相 / 豆包 Seedream / Stable Diffusion 等兼容服务。
 *
 * <p>降级策略：未配置基址、鉴权失败、调用异常或解析不到图片时，回退本地占位图，
 * 保证编排链路不被外部素材服务故障阻断。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteImageAssetProvider implements AssetProvider {

    private final AssetProperties props;
    private final RestClient.Builder restClientBuilder;
    private final PlaceholderAssetProvider placeholder;

    @Override
    public String name() {
        return "remote";
    }

    @Override
    public String generateImage(String prompt, String refName) {
        AssetProperties.Remote remote = props.getRemote();
        if (remote.getBaseUrl() == null || remote.getBaseUrl().isBlank()) {
            log.warn("远程文生图未配置 base-url，回退占位图");
            return placeholder.generateImage(prompt, refName);
        }
        try {
            RestClient client = restClientBuilder.build();
            String body = JSONUtil.toJsonStr(Map.of(
                    "model", blank(remote.getModel(), "text-to-image"),
                    "prompt", prompt,
                    "size", remote.getSize(),
                    "n", 1));
            String resp = client.post()
                    .uri(remote.getBaseUrl() + "/images/generations")
                    .header("Authorization", "Bearer " + remote.getApiKey())
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JSONObject obj = JSONUtil.parseObj(resp);
            JSONArray data = obj.getJSONArray("data");
            if (data == null || data.isEmpty()) {
                return placeholder.generateImage(prompt, refName);
            }
            JSONObject first = data.getJSONObject(0);
            String url = first.getStr("url");
            if (url != null && !url.isBlank()) {
                return downloadOrFallback(url, prompt, refName);
            }
            String b64 = first.getStr("b64_json");
            if (b64 != null && !b64.isBlank()) {
                return saveBase64(b64);
            }
            return placeholder.generateImage(prompt, refName);
        } catch (Exception e) {
            log.warn("远程文生图失败，回退占位图: {}", e.getMessage());
            return placeholder.generateImage(prompt, refName);
        }
    }

    @Override
    public String generateVideo(String imageUrl, String prompt, Integer duration) {
        // 视频模型对接预留：当前以关键帧占位，后续接入 ffmpeg / 视频大模型
        return imageUrl;
    }

    /** 下载远程图片到本地存储；下载失败则回传远程地址 */
    private String downloadOrFallback(String url, String prompt, String refName) {
        try {
            byte[] bytes = restClientBuilder.build().get().uri(url).retrieve().body(byte[].class);
            if (bytes == null || bytes.length == 0) {
                return url;
            }
            String filename = "img_" + IdUtil.fastSimpleUUID() + ".png";
            Path dir = Paths.get(props.getStorageDir(), "image");
            Files.createDirectories(dir);
            Files.write(dir.resolve(filename), bytes);
            log.info("远程文生图已落本地: {}", filename);
            return "/asset/files/image/" + filename;
        } catch (Exception e) {
            log.warn("远程图片下载失败，回传远程地址: {}", e.getMessage());
            return url;
        }
    }

    private String saveBase64(String b64) throws Exception {
        byte[] bytes = Base64.getDecoder().decode(b64);
        String filename = "img_" + IdUtil.fastSimpleUUID() + ".png";
        Path dir = Paths.get(props.getStorageDir(), "image");
        Files.createDirectories(dir);
        Files.write(dir.resolve(filename), bytes);
        return "/asset/files/image/" + filename;
    }

    private String blank(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v;
    }
}
