package com.llm.testplatform.playwright;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.model.PageSnapshot;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitUntilState;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Playwright 上下文信息 - 封装一个测试运行的浏览器上下文
 */
@Slf4j
@Getter
public class PlaywrightContextInfo {

    private final String runId;
    private final BrowserContext context;
    private final Page page;
    private final List<String> consoleLogs;
    private final List<Map<String, Object>> networkLogs;
    private final PlaywrightConfig config;
    private final LocalDateTime createdAt;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PlaywrightContextInfo(String runId, BrowserContext context, Page page,
                                 List<String> consoleLogs, List<Map<String, Object>> networkLogs,
                                 PlaywrightConfig config) {
        this.runId = runId;
        this.context = context;
        this.page = page;
        this.consoleLogs = consoleLogs;
        this.networkLogs = networkLogs;
        this.config = config;
        this.createdAt = LocalDateTime.now();
    }

    /**
     * 导航到 URL
     */
    public void navigate(String url) throws ExecutionException {
        try {
            log.info("[{}] 导航到: {}", runId, url);
            page.navigate(url, new Page.NavigateOptions()
                .setWaitUntil(WaitUntilState.NETWORKIDLE));
            log.info("[{}] ✅ 导航成功", runId);
        } catch (Exception e) {
            log.error("[{}] ❌ 导航失败: {}", runId, url, e);
            throw new ExecutionException("导航失败: " + e.getMessage(), e);
        }
    }

    /**
     * 点击元素
     */
    public void click(String selector) throws ExecutionException {
        try {
            log.info("[{}] 点击元素: {}", runId, selector);
            page.click(selector);
            log.info("[{}] ✅ 点击成功", runId);
        } catch (Exception e) {
            log.error("[{}] ❌ 点击失败: {}", runId, selector, e);
            throw new ExecutionException("点击失败: " + e.getMessage(), e);
        }
    }

    /**
     * 填充输入框
     */
    public void fill(String selector, String text) throws ExecutionException {
        try {
            log.info("[{}] 填充输入框: {} = {}", runId, selector, text);
            page.fill(selector, text);
            log.info("[{}] ✅ 填充成功", runId);
        } catch (Exception e) {
            log.error("[{}] ❌ 填充失败: {}", runId, selector, e);
            throw new ExecutionException("填充失败: " + e.getMessage(), e);
        }
    }

    /**
     * 获取元素文本
     */
    public String getText(String selector) throws ExecutionException {
        try {
            String text = page.textContent(selector);
            log.info("[{}] 获取文本: {} = {}", runId, selector, text);
            return text;
        } catch (Exception e) {
            log.error("[{}] ❌ 获取文本失败: {}", runId, selector, e);
            throw new ExecutionException("获取文本失败: " + e.getMessage(), e);
        }
    }

    /**
     * 检查元素是否可见
     */
    public boolean isVisible(String selector) throws ExecutionException {
        try {
            boolean visible = page.isVisible(selector);
            log.info("[{}] 检查可见性: {} = {}", runId, selector, visible);
            return visible;
        } catch (Exception e) {
            log.error("[{}] ❌ 检查可见性失败: {}", runId, selector, e);
            throw new ExecutionException("检查可见性失败: " + e.getMessage(), e);
        }
    }

    /**
     * 等待元素出现
     */
    public void waitForSelector(String selector, int timeoutMs) throws ExecutionException {
        try {
            log.info("[{}] 等待元素: {}", runId, selector);
            page.waitForSelector(selector, new Page.WaitForSelectorOptions()
                .setTimeout(timeoutMs));
            log.info("[{}] ✅ 元素出现", runId);
        } catch (Exception e) {
            log.error("[{}] ❌ 等待元素超时: {}", runId, selector, e);
            throw new ExecutionException("等待元素超时: " + e.getMessage(), e);
        }
    }

    /**
     * 等待 URL 改变
     */
    public void waitForNavigation(String urlPattern, int timeoutMs) throws ExecutionException {
        try {
            log.info("[{}] 等待导航: {}", runId, urlPattern);
            page.waitForURL(urlPattern, new Page.WaitForURLOptions()
                .setTimeout(timeoutMs));
            log.info("[{}] ✅ 页面导航完成", runId);
        } catch (Exception e) {
            log.error("[{}] ❌ 等待导航超时: {}", runId, urlPattern, e);
            throw new ExecutionException("等待导航超时: " + e.getMessage(), e);
        }
    }

    /**
     * 截图并保存
     */
    public String takeScreenshot(String testName) throws ExecutionException {
        try {
            Path screenshotDir = Paths.get(config.getArtifactBaseDir(), "screenshots");
            Files.createDirectories(screenshotDir);

            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String filename = String.format("%s_%s_%d.png", testName, timestamp, System.nanoTime());
            Path screenshotPath = screenshotDir.resolve(filename);

            page.screenshot(new Page.ScreenshotOptions()
                .setPath(screenshotPath)
                .setFullPage(true));

            log.info("[{}] ✅ 截图已保存: {}", runId, screenshotPath);
            return screenshotPath.toString();
        } catch (Exception e) {
            log.error("[{}] ❌ 截图失败", runId, e);
            throw new ExecutionException("截图失败: " + e.getMessage(), e);
        }
    }

    /**
     * 采集页面快照信息
     */
    public PageSnapshot capturePageSnapshot(String projectId, String sessionId) throws Exception {
        if (!config.isEnablePageSnapshot()) {
            log.warn("[{}] 页面快照采集已禁用", runId);
            return null;
        }

        log.info("[{}] 开始采集页面快照: project={}, session={}", runId, projectId, sessionId);

        try {
            // 等待页面完全加载（最多 5 秒）
            page.waitForLoadState();

            String url = page.url();
            String title = page.title();

            // 采集基本信息
            Map<String, Object> snapshotData = new HashMap<>();
            snapshotData.put("url", url);
            snapshotData.put("title", title);
            snapshotData.put("timestamp", LocalDateTime.now());
            snapshotData.put("projectId", projectId);
            snapshotData.put("sessionId", sessionId);
            snapshotData.put("browserType", config.getBrowserType());
            snapshotData.put("viewportWidth", config.getViewportWidth());
            snapshotData.put("viewportHeight", config.getViewportHeight());
            snapshotData.put("locale", config.getLocale());
            snapshotData.put("timezone", config.getTimezone());

            // 采集 DOM 元素信息
            @SuppressWarnings("unchecked")
            Map<String, Object> domInfo = (Map<String, Object>) page.evaluate("""
                () => {
                    return {
                        elementCount: document.querySelectorAll('*').length,
                        interactiveElements: document.querySelectorAll('button, a, input, [role="button"]').length,
                        title: document.title,
                        url: window.location.href,
                        viewport: {
                            width: window.innerWidth,
                            height: window.innerHeight
                        }
                    };
                }
                """);
            snapshotData.put("domInfo", domInfo);

            // 采集控制台日志
            snapshotData.put("consoleLogs", consoleLogs);

            // 采集网络请求
            snapshotData.put("networkRequests", networkLogs);

            // 创建 PageSnapshot 模型
            PageSnapshot snapshot = new PageSnapshot();
            snapshot.setProjectId(projectId);
            snapshot.setSessionId(sessionId);
            snapshot.setUrl(url);
            snapshot.setTitle(title);
            snapshot.setPageStructure(objectMapper.writeValueAsString(snapshotData));
            snapshot.setCreatedAt(LocalDateTime.now());

            // 保存快照到文件
            String snapshotId = UUID.randomUUID().toString();
            snapshot.setId(snapshotId);

            Path snapshotDir = Paths.get(config.getSnapshotDir());
            Files.createDirectories(snapshotDir);

            Path snapshotFile = snapshotDir.resolve(snapshotId + ".json");
            Files.write(snapshotFile, objectMapper.writerWithDefaultPrettyPrinter()
                .writeValueAsBytes(snapshotData));

            // 同步采集全页截图（用于传给 LLM 进行视觉分析）
            try {
                Path screenshotDir = snapshotDir.resolve("screenshots");
                Files.createDirectories(screenshotDir);
                Path screenshotFile = screenshotDir.resolve(snapshotId + ".png");
                page.screenshot(new Page.ScreenshotOptions()
                    .setPath(screenshotFile)
                    .setFullPage(true));
                snapshot.setScreenshotPath(screenshotFile.toString());
                log.info("[{}] 快照截图已保存: {}", runId, screenshotFile);
            } catch (Exception screenshotEx) {
                log.warn("[{}] 快照截图采集失败（不影响快照本身）: {}", runId, screenshotEx.getMessage());
            }

            log.info("[{}] ✅ 页面快照已采集: id={}", runId, snapshotId);
            return snapshot;

        } catch (Exception e) {
            log.error("[{}] ❌ 采集页面快照失败", runId, e);
            throw new ExecutionException("采集页面快照失败: " + e.getMessage(), e);
        }
    }

    /**
     * 获取当前页面的所有 API 调用
     */
    public List<Map<String, Object>> getNetworkCalls() {
        return new ArrayList<>(networkLogs);
    }

    /**
     * 获取当前页面的所有控制台日志
     */
    public List<String> getConsoleLogs() {
        return new ArrayList<>(consoleLogs);
    }

    /**
     * 获取当前 URL
     */
    public String getCurrentUrl() {
        return page.url();
    }

    /**
     * 获取当前标题
     */
    public String getPageTitle() {
        return page.title();
    }
}
