package com.videogenagent.asset.provider;

/**
 * 素材生成 Provider 抽象：屏蔽占位图、远程文生图、视频模型等不同实现。
 *
 * <p>对应第三方能力对接的适配层：新增厂商只需实现本接口并按名注册，
 * 工具层 / 控制器不感知具体厂商，返回值约定不变（图片 / 视频可访问地址）。
 */
public interface AssetProvider {

    /** Provider 标识：placeholder=本地占位图；remote=远程文生图 */
    String name();

    /**
     * 生成关键帧图片。
     *
     * @param prompt  画面提示词
     * @param refName 参考角色 / 场景名（可选）
     * @return 图片可访问地址
     */
    String generateImage(String prompt, String refName);

    /**
     * 关键帧生成视频片段。
     *
     * @param imageUrl 关键帧地址
     * @param prompt   画面 / 动作提示词
     * @param duration 时长（秒）
     * @return 视频可访问地址
     */
    String generateVideo(String imageUrl, String prompt, Integer duration);
}
