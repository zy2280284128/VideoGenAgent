package com.videogenagent.asset.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "asset")
public class AssetProperties {

    /** 素材存储根目录 */
    private String storageDir;

    /** 图片生成方式：placeholder=本地占位图；remote=远程文生图接口 */
    private String imageProvider = "placeholder";

    /** 视频生成方式：mock=占位；remote=远程文生/图生视频接口 */
    private String videoProvider = "mock";

    /** 远程素材接口配置（image-provider/video-provider=remote 时生效） */
    private Remote remote = new Remote();

    @Data
    public static class Remote {
        /** 文生图接口基址（OpenAI 兼容 /images/generations），留空则回退占位 */
        private String baseUrl = "";
        /** 文生图接口密钥 */
        private String apiKey = "";
        /** 文生图模型名 */
        private String model = "";
        /** 画面尺寸，如 1024x1024 */
        private String size = "1024x1024";

        /** 视频接口基址（文生视频 / 图生视频），留空则视频回退占位 */
        private String videoBaseUrl = "";
        /** 视频接口密钥 */
        private String videoApiKey = "";
        /** 视频模型名 */
        private String videoModel = "";
        /** 异步任务轮询最大次数 */
        private int pollMaxAttempts = 10;
        /** 轮询间隔（秒） */
        private long pollIntervalSeconds = 3;
    }
}
