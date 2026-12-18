package com.videogenagent.asset.provider;

import cn.hutool.core.util.IdUtil;
import com.videogenagent.asset.config.AssetProperties;
import com.videogenagent.common.api.ResultCode;
import com.videogenagent.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地占位素材 Provider：生成带提示词文字的占位关键帧；视频以关键帧占位。
 * 未接入真实文生图 / 视频模型时的默认兜底实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlaceholderAssetProvider implements AssetProvider {

    private final AssetProperties props;

    @Override
    public String name() {
        return "placeholder";
    }

    @Override
    public String generateImage(String prompt, String refName) {
        try {
            String filename = "img_" + IdUtil.fastSimpleUUID() + ".png";
            Path dir = Paths.get(props.getStorageDir(), "image");
            Files.createDirectories(dir);

            BufferedImage img = new BufferedImage(800, 450, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(new Color(30, 34, 46));
            g.fillRect(0, 0, 800, 450);

            g.setColor(new Color(90, 130, 200));
            g.setFont(new Font("SansSerif", Font.BOLD, 22));
            g.drawString(refName == null || refName.isBlank() ? "Scene" : refName, 40, 70);

            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.PLAIN, 16));
            List<String> lines = wrap(prompt, 38);
            int y = 120;
            for (String line : lines) {
                g.drawString(line, 40, y);
                y += 28;
            }

            g.setColor(Color.GRAY);
            g.setFont(new Font("SansSerif", Font.ITALIC, 12));
            g.drawString("placeholder image · replace with real text-to-image", 40, 420);
            g.dispose();

            ImageIO.write(img, "png", dir.resolve(filename).toFile());
            log.info("占位图已生成: {}", filename);
            return "/asset/files/image/" + filename;
        } catch (IOException e) {
            throw new BizException(ResultCode.ASSET_STORE_FAILED, e.getMessage());
        }
    }

    @Override
    public String generateVideo(String imageUrl, String prompt, Integer duration) {
        log.info("视频生成占位 imageUrl={} duration={}", imageUrl, duration);
        return imageUrl;
    }

    private List<String> wrap(String text, int width) {
        if (text == null || text.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < text.length(); i += width) {
            out.add(text.substring(i, Math.min(i + width, text.length())));
        }
        return out;
    }
}
