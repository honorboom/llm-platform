package com.llm.testplatform.playwright;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.model.PageSnapshot;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Playwright 上下文管理器 - 统一管理浏览器、页面、上下文
 * 支持多个并发测试，每个 runId 对应一个独立的上下文
 */
@Slf4j
@Getter
public class PlaywrightContextManager {

    private final PlaywrightConfig config;
    private final ObjectMapper objectMapper;
    private final Map<String, PlaywrightContextInfo> contextMap = new ConcurrentHashMap<>();

    private Playwright playwright;
    private Browser browser;

    public PlaywrightContextManager(PlaywrightConfig config, ObjectMapper objectMapper) {
        this.config = config;
        this.objectMapper = objectMapper;
        config.validate();
    }

    /**
     * 初始化 Playwright 和浏览器
     */
    public synchronized void initialize() throws ExecutionException {
        if (playwright != null) {
            log.info("Playwright 已初始化，跳过重复初始化");
            return;
        }

        try {
            log.info("初始化 Playwright 浏览器: type={}, headless={}",
                config.getBrowserType(), config.isHeadless());

            playwright = Playwright.create();

            browser = switch (config.getBrowserType()) {
                case "firefox" -> playwright.firefox().launch(new BrowserType.LaunchOptions()
                    .setHeadless(config.isHeadless()));
                case "webkit" -> playwright.webkit().launch(new BrowserType.LaunchOptions()
                    .setHeadless(config.isHeadless()));
                default -> playwright.chromium().launch(new BrowserType.LaunchOptions()
                    .setHeadless(config.isHeadless()));
            };

            log.info("✅ Playwright 初始化成功");

        } catch (Exception e) {
            log.error("❌ Playwright 初始化失败", e);
            throw new ExecutionException("无法初始化 Playwright: " + e.getMessage(), e);
        }
    }

    /**
     * 为一个测试 run 创建新的 BrowserContext
     */
    public synchronized PlaywrightContextInfo createContext(String runId) throws ExecutionException {
        if (browser == null) {
            initialize();
        }

        try {
            log.info("[{}] 创建新的 BrowserContext", runId);

            // 创建上下文选项
            Browser.NewContextOptions options = new Browser.NewContextOptions()
                .setViewportSize(config.getViewportWidth(), config.getViewportHeight())
                .setIgnoreHTTPSErrors(config.isAcceptInsecureCerts())
                .setLocale(config.getLocale())
                .setTimezoneId(config.getTimezone());

            // 设置 User-Agent
            if (config.getUserAgent() != null && !config.getUserAgent().isEmpty()) {
                options.setUserAgent(config.getUserAgent());
            }

            // 创建上下文
            BrowserContext context = browser.newContext(options);

            // 设置超时
            context.setDefaultTimeout(config.getTimeout());

            // 创建页面
            Page page = context.newPage();

            // 配置网络监听和日志
            List<String> consoleLogs = Collections.synchronizedList(new ArrayList<>());
            List<Map<String, Object>> networkLogs = Collections.synchronizedList(new ArrayList<>());

            if (config.isCaptureConsole()) {
                page.onConsoleMessage(msg -> {
                    String logEntry = String.format("[%s] %s: %s", msg.type(), msg.location(), msg.text());
                    consoleLogs.add(logEntry);
                    log.debug("[{}] 页面日志: {}", runId, logEntry);
                });
            }

            if (config.isCaptureNetworkLog()) {
                page.onRequest(request -> {
                    Map<String, Object> reqInfo = new HashMap<>();
                    reqInfo.put("method", request.method());
                    reqInfo.put("url", request.url());
                    reqInfo.put("timestamp", System.currentTimeMillis());
                    networkLogs.add(reqInfo);
                });
            }

            // 启用 Trace 录制
            if (config.isRecordTrace()) {
                Files.createDirectories(Paths.get(config.getRecordTraceDir()));
                context.tracing().start(new Tracing.StartOptions()
                    .setScreenshots(true)
                    .setSnapshots(true)
                    .setSources(true));
            }

            PlaywrightContextInfo contextInfo = new PlaywrightContextInfo(runId, context, page,
                consoleLogs, networkLogs, config);
            contextMap.put(runId, contextInfo);

            log.info("[{}] ✅ BrowserContext 创建成功", runId);
            return contextInfo;

        } catch (IOException e) {
            log.error("[{}] ❌ 创建 BrowserContext 失败", runId, e);
            throw new ExecutionException("无法创建 BrowserContext: " + e.getMessage(), e);
        }
    }

    /**
     * 获取已存在的上下文，如果不存在则创建新的
     */
    public PlaywrightContextInfo getOrCreateContext(String runId) throws ExecutionException {
        PlaywrightContextInfo existing = contextMap.get(runId);
        if (existing != null) {
            return existing;
        }
        return createContext(runId);
    }

    /**
     * 获取上下文
     */
    public PlaywrightContextInfo getContext(String runId) {
        return contextMap.get(runId);
    }

    /**
     * 停止 Tracing 并将 trace 文件导出到指定路径，然后关闭上下文。
     * 专为录制流程设计：trace 需要保存到录制资产目录而非默认 traces 目录。
     */
    public void stopTracingAndClose(String runId, Path tracePath) {
        PlaywrightContextInfo contextInfo = contextMap.remove(runId);
        if (contextInfo == null) {
            log.warn("[{}] 上下文不存在，无法停止 Tracing", runId);
            return;
        }
        try {
            log.info("[{}] 停止 Tracing 并导出到: {}", runId, tracePath);

            // 确保目标目录存在
            Files.createDirectories(tracePath.getParent());

            // 停止 tracing 并导出到指定路径
            contextInfo.getContext().tracing().stop(new Tracing.StopOptions()
                .setPath(tracePath));
            log.info("[{}] Trace 已保存: {}", runId, tracePath);

            // 关闭页面和上下文
            contextInfo.getPage().close();
            contextInfo.getContext().close();

            log.info("[{}] BrowserContext 已关闭（录制模式）", runId);
        } catch (Exception e) {
            log.error("[{}] 停止 Tracing 并关闭上下文失败", runId, e);
        }
    }

    /**
     * 关闭并清理一个测试的上下文
     */
    public void closeContext(String runId) {
        PlaywrightContextInfo contextInfo = contextMap.remove(runId);
        if (contextInfo != null) {
            try {
                log.info("[{}] 关闭 BrowserContext", runId);

                // 停止 Trace 录制
                if (config.isRecordTrace()) {
                    Path tracePath = Paths.get(config.getRecordTraceDir())
                        .resolve(runId + "_" + System.currentTimeMillis() + ".zip");
                    contextInfo.getContext().tracing().stop(new Tracing.StopOptions()
                        .setPath(tracePath));
                    log.info("[{}] Trace 已保存: {}", runId, tracePath);
                }

                // 关闭页面和上下文
                contextInfo.getPage().close();
                contextInfo.getContext().close();

                log.info("[{}] ✅ BrowserContext 已关闭", runId);
            } catch (Exception e) {
                log.error("[{}] ❌ 关闭 BrowserContext 失败", runId, e);
            }
        }
    }

    /**
     * 关闭所有上下文并清理资源
     */
    public synchronized void closeAll() {
        log.info("关闭所有 BrowserContext");
        contextMap.keySet().forEach(this::closeContext);
        contextMap.clear();

        if (browser != null) {
            try {
                browser.close();
                log.info("✅ 浏览器已关闭");
            } catch (Exception e) {
                log.error("❌ 关闭浏览器失败", e);
            }
        }

        if (playwright != null) {
            try {
                playwright.close();
                log.info("✅ Playwright 已关闭");
            } catch (Exception e) {
                log.error("❌ 关闭 Playwright 失败", e);
            }
        }

        browser = null;
        playwright = null;
    }

    /**
     * 为录制模式注入用户交互捕获脚本。
     * 使用 context.addInitScript() 确保每次页面导航后脚本都会重新注入。
     * 捕获的事件存储在 window.__recordedEvents 中。
     */
    public void injectRecordingScript(String runId) {
        PlaywrightContextInfo contextInfo = contextMap.get(runId);
        if (contextInfo == null) {
            log.warn("[{}] 上下文不存在，无法注入录制脚本", runId);
            return;
        }

        String script = """
            if (!window.__recordingInjected) {
                window.__recordingInjected = true;
                window.__recordedEvents = window.__recordedEvents || [];
                window.__recordingStartTime = window.__recordingStartTime || Date.now();

                function getSelector(el) {
                    if (!el || !el.tagName) return '';
                    if (el.id) return '#' + el.id;
                    if (el.getAttribute && el.getAttribute('data-testid'))
                        return '[data-testid="' + el.getAttribute('data-testid') + '"]';
                    if (el.getAttribute && el.getAttribute('name'))
                        return el.tagName.toLowerCase() + '[name="' + el.getAttribute('name') + '"]';
                    if (el.getAttribute && el.getAttribute('placeholder'))
                        return el.tagName.toLowerCase() + '[placeholder="' + el.getAttribute('placeholder') + '"]';
                    var selector = el.tagName.toLowerCase();
                    if (el.className && typeof el.className === 'string' && el.className.trim()) {
                        selector += '.' + el.className.trim().split(/\\s+/).slice(0, 2).join('.');
                    }
                    return selector;
                }

                function getLabel(el) {
                    if (!el) return '';
                    var text = el.textContent || '';
                    text = text.trim().substring(0, 80);
                    if (!text && el.getAttribute) {
                        text = el.getAttribute('aria-label') || el.getAttribute('title')
                            || el.getAttribute('placeholder') || el.getAttribute('alt') || '';
                    }
                    return text;
                }

                document.addEventListener('click', function(e) {
                    var t = e.target;
                    window.__recordedEvents.push({
                        action: 'click',
                        timestamp_ms: Date.now() - window.__recordingStartTime,
                        selector: getSelector(t),
                        label: getLabel(t),
                        tag: t.tagName ? t.tagName.toLowerCase() : '',
                        url: window.location.href
                    });
                }, true);

                document.addEventListener('change', function(e) {
                    var t = e.target;
                    var tag = t.tagName ? t.tagName.toLowerCase() : '';
                    if (tag === 'input' || tag === 'textarea' || tag === 'select') {
                        var val = t.value || '';
                        window.__recordedEvents.push({
                            action: tag === 'select' ? 'select' : 'fill',
                            timestamp_ms: Date.now() - window.__recordingStartTime,
                            selector: getSelector(t),
                            label: getLabel(t),
                            value_masked: val.length > 3 ? '***' : val,
                            tag: tag,
                            url: window.location.href
                        });
                    }
                }, true);

                var origPushState = history.pushState;
                history.pushState = function() {
                    origPushState.apply(history, arguments);
                    window.__recordedEvents.push({
                        action: 'navigate',
                        timestamp_ms: Date.now() - window.__recordingStartTime,
                        url: window.location.href
                    });
                };

                window.addEventListener('popstate', function() {
                    window.__recordedEvents.push({
                        action: 'navigate',
                        timestamp_ms: Date.now() - window.__recordingStartTime,
                        url: window.location.href
                    });
                });

                window.addEventListener('beforeunload', function() {
                    // 在页面卸载前把事件存到 sessionStorage，新页面加载时恢复
                    try {
                        var existing = JSON.parse(sessionStorage.getItem('__recordedEvents') || '[]');
                        var merged = existing.concat(window.__recordedEvents);
                        sessionStorage.setItem('__recordedEvents', JSON.stringify(merged));
                        sessionStorage.setItem('__recordingStartTime', String(window.__recordingStartTime));
                    } catch(e) {}
                });

                // 恢复之前页面的事件
                try {
                    var prev = JSON.parse(sessionStorage.getItem('__recordedEvents') || '[]');
                    if (prev.length > 0) {
                        window.__recordedEvents = prev.concat(window.__recordedEvents);
                        sessionStorage.removeItem('__recordedEvents');
                    }
                    var prevStart = sessionStorage.getItem('__recordingStartTime');
                    if (prevStart) {
                        window.__recordingStartTime = parseInt(prevStart);
                        sessionStorage.removeItem('__recordingStartTime');
                    }
                } catch(e) {}
            }
            """;

        contextInfo.getContext().addInitScript(script);
        // 也在当前页面立即执行一次
        try {
            contextInfo.getPage().evaluate(script);
        } catch (Exception e) {
            log.debug("[{}] 当前页面注入录制脚本失败（页面可能尚未就绪）: {}", runId, e.getMessage());
        }
        log.info("[{}] 录制事件捕获脚本已注入", runId);
    }

    /**
     * 从浏览器中提取捕获的用户交互事件。
     * 必须在关闭浏览器之前调用。
     *
     * @return 捕获的事件列表，每个事件是一个 Map
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> extractRecordedEvents(String runId) {
        PlaywrightContextInfo contextInfo = contextMap.get(runId);
        if (contextInfo == null) {
            log.warn("[{}] 上下文不存在，无法提取录制事件", runId);
            return List.of();
        }

        try {
            Object result = contextInfo.getPage().evaluate(
                "() => window.__recordedEvents || []");
            if (result instanceof List<?> list) {
                log.info("[{}] 提取到 {} 个录制事件", runId, list.size());
                return (List<Map<String, Object>>) result;
            }
        } catch (Exception e) {
            log.error("[{}] 提取录制事件失败: {}", runId, e.getMessage());
        }
        return List.of();
    }

    /**
     * 采集当前页面的快照信息
     * 包括页面元数据、元素、API 观测等
     */
    public PageSnapshot capturePageSnapshot(String runId, String projectId, String environmentId)
            throws Exception {
        PlaywrightContextInfo contextInfo = getContext(runId);
        if (contextInfo == null) {
            throw new ExecutionException("上下文不存在: " + runId);
        }

        return contextInfo.capturePageSnapshot(projectId, environmentId);
    }

    /**
     * 获取上下文的统计信息（用于监控）
     */
    public Map<String, Object> getContextStats(String runId) {
        PlaywrightContextInfo contextInfo = getContext(runId);
        if (contextInfo == null) {
            return null;
        }

        Map<String, Object> stats = new HashMap<>();
        stats.put("runId", runId);
        stats.put("createdAt", contextInfo.getCreatedAt());
        stats.put("consoleLogs", contextInfo.getConsoleLogs().size());
        stats.put("networkRequests", contextInfo.getNetworkLogs().size());
        return stats;
    }
}
