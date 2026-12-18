package com.videogenagent.asset.controller;

import com.videogenagent.asset.service.AssetService;
import com.videogenagent.common.api.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/asset")
@RequiredArgsConstructor
public class AssetController {

    private final AssetService assetService;

    /** 生成关键帧图片 */
    @PostMapping("/image")
    public R<Map<String, String>> image(@RequestBody Map<String, String> body) {
        String url = assetService.generateImage(body.get("prompt"), body.get("refName"));
        return R.ok(Map.of("imageUrl", url));
    }

    /** 关键帧生成视频片段 */
    @PostMapping("/video")
    public R<Map<String, String>> video(@RequestBody Map<String, Object> body) {
        String imageUrl = (String) body.get("imageUrl");
        String prompt = (String) body.get("prompt");
        Integer duration = body.get("duration") == null ? 3 : Integer.parseInt(body.get("duration").toString());
        String url = assetService.generateVideo(imageUrl, prompt, duration);
        return R.ok(Map.of("videoUrl", url));
    }
}
