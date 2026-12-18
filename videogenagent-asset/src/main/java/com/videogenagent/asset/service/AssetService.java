package com.videogenagent.asset.service;

import com.videogenagent.asset.config.AssetProperties;
import com.videogenagent.asset.provider.PlaceholderAssetProvider;
import com.videogenagent.asset.provider.RemoteImageAssetProvider;
import com.videogenagent.asset.provider.RemoteVideoAssetProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 素材编排服务：图片 / 视频分别按配置选择占位或远程 Provider，
 * 对上层控制器与 Agent 工具屏蔽厂商差异，返回值约定不变。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssetService {

    private final AssetProperties props;
    private final PlaceholderAssetProvider placeholder;
    private final RemoteImageAssetProvider remoteImage;
    private final RemoteVideoAssetProvider remoteVideo;

    /** 生成关键帧图片；remote 走远程文生图，其余走占位（远程内部失败也会降级占位） */
    public String generateImage(String prompt, String refName) {
        return "remote".equals(props.getImageProvider())
                ? remoteImage.generateImage(prompt, refName)
                : placeholder.generateImage(prompt, refName);
    }

    /** 关键帧生成视频片段；remote 走远程视频（异步提交 + 轮询），其余以关键帧占位 */
    public String generateVideo(String imageUrl, String prompt, Integer duration) {
        return "remote".equals(props.getVideoProvider())
                ? remoteVideo.generateVideo(imageUrl, prompt, duration)
                : placeholder.generateVideo(imageUrl, prompt, duration);
    }
}
