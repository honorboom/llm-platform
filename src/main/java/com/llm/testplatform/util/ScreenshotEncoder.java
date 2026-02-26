package com.llm.testplatform.util;

import lombok.extern.slf4j.Slf4j;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/**
 * 截图编码工具类
 *
 * 负责将截图文件读取、缩放到 Claude API 支持的尺寸范围内，并编码为 base64 字符串。
 *
 * Claude API 图片限制：
 * - 单张最大 5MB（base64 编码前）
 * - 推荐分辨率 1568×1568 以内
 * - 支持格式：PNG、JPEG、GIF、WebP
 */
@Slf4j
public class ScreenshotEncoder {

    private static final int MAX_WIDTH = 1568;
    private static final int MAX_HEIGHT = 1568;
    private static final long MAX_FILE_SIZE_BYTES = 4 * 1024 * 1024; // 4MB，留 1MB 余量

    private ScreenshotEncoder() {
        // 工具类，禁止实例化
    }

    /**
     * 从文件路径读取截图并编码为 base64。
     * 自动缩放超大图片。
     *
     * @param filePath 截图文件路径
     * @return base64 编码字符串，文件不存在或处理失败返回 null
     */
    public static String encodeScreenshot(String filePath) {
        if (filePath == null) return null;
        return encodeScreenshot(Path.of(filePath));
    }

    /**
     * 从 Path 读取截图并编码为 base64。
     */
    public static String encodeScreenshot(Path filePath) {
        if (filePath == null || !Files.exists(filePath)) {
            log.warn("截图文件不存在: {}", filePath);
            return null;
        }

        try {
            byte[] originalBytes = Files.readAllBytes(filePath);
            return encodeWithResize(originalBytes);
        } catch (Exception e) {
            log.error("截图编码失败: {}", filePath, e);
            return null;
        }
    }

    /**
     * 从字节数组编码（用于从 zip 中提取的截图）。
     *
     * @param imageBytes 图片字节数据
     * @return base64 编码字符串，或 null
     */
    public static String encodeFromBytes(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) return null;

        try {
            return encodeWithResize(imageBytes);
        } catch (Exception e) {
            log.error("截图字节编码失败", e);
            return null;
        }
    }

    /**
     * 根据文件路径推断 media type。
     */
    public static String getMediaType(String filePath) {
        if (filePath == null) return "image/png";
        String lower = filePath.toLowerCase();
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        return "image/png";
    }

    // ════════════════ 内部方法 ════════════════

    private static String encodeWithResize(byte[] originalBytes) throws IOException {
        // 如果文件足够小且尺寸合适，直接编码
        if (originalBytes.length <= MAX_FILE_SIZE_BYTES) {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(originalBytes));
            if (img != null && img.getWidth() <= MAX_WIDTH && img.getHeight() <= MAX_HEIGHT) {
                return Base64.getEncoder().encodeToString(originalBytes);
            }
        }

        // 需要缩放
        return resizeAndEncode(originalBytes);
    }

    private static String resizeAndEncode(byte[] originalBytes) throws IOException {
        BufferedImage original = ImageIO.read(new ByteArrayInputStream(originalBytes));
        if (original == null) {
            log.warn("无法解析图片数据（可能格式不支持）");
            return null;
        }

        // 计算缩放比例，保持宽高比
        double scaleX = (double) MAX_WIDTH / original.getWidth();
        double scaleY = (double) MAX_HEIGHT / original.getHeight();
        double scale = Math.min(1.0, Math.min(scaleX, scaleY));

        int newWidth = (int) (original.getWidth() * scale);
        int newHeight = (int) (original.getHeight() * scale);

        // 缩放图片
        BufferedImage resized = new BufferedImage(newWidth, newHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = resized.createGraphics();
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2d.drawImage(original.getScaledInstance(newWidth, newHeight, Image.SCALE_SMOOTH), 0, 0, null);
        g2d.dispose();

        // 输出为 PNG
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(resized, "png", baos);

        byte[] result = baos.toByteArray();
        log.info("截图已缩放: {}x{} -> {}x{}, {}KB -> {}KB",
                original.getWidth(), original.getHeight(),
                newWidth, newHeight,
                originalBytes.length / 1024, result.length / 1024);

        return Base64.getEncoder().encodeToString(result);
    }
}
