package com.llm.testplatform.executor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.TestDsl;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.model.StepResult;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.LocatorChain;
import com.llm.testplatform.util.ArtifactPathUtil;
import com.llm.testplatform.util.SelectorParser;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * UI 执行器 - 使用 Playwright 执行 UI 步骤
 */
@Component
@Slf4j
public class UIExecutor implements Executor {

    @Value("${playwright.headless:true}")
    private boolean headless;

    @Value("${playwright.timeout:30000}")
    private int timeout;

    private final SelectorParser selectorParser;
    private final ObjectMapper objectMapper;
    private final ArtifactPathUtil artifactPathUtil;
    private final ElementRegistry elementRegistry;

    // 上下文存储：runId -> Context（用于共享 cookies 等，线程安全）
    private final Map<String, PlaywrightContext> contextMap = new ConcurrentHashMap<>();

    public UIExecutor(SelectorParser selectorParser, ObjectMapper objectMapper, ArtifactPathUtil artifactPathUtil,
                      ElementRegistry elementRegistry) {
        this.selectorParser = selectorParser;
        this.objectMapper = objectMapper;
        this.artifactPathUtil = artifactPathUtil;
        this.elementRegistry = elementRegistry;
    }

    @Override
    public boolean supports(String stepType) {
        return stepType.startsWith("ui.") || stepType.startsWith("net.");
    }

    @Override
    public StepResult execute(String runId, TestDsl.Step step, Map<String, Object> data) throws Exception {
        long startTime = System.currentTimeMillis();
        String stepType = step.getType();
        String stepId = step.getId();

        log.info("[{}] 开始执行步骤: type={}, stepId={}", runId, stepType, stepId);

        try {
            PlaywrightContext ctx = getOrCreateContext(runId);
            log.debug("[{}] Playwright 上下文已获取，开始执行步骤逻辑", runId);

            StepResult result = switch (stepType) {
                case "ui.goto" -> {
                    log.debug("[{}] 执行 ui.goto 步骤", runId);
                    yield handleUiGoto(runId, step, ctx, data);
                }
                case "ui.click" -> {
                    log.debug("[{}] 执行 ui.click 步骤", runId);
                    yield handleUiClick(runId, step, ctx);
                }
                case "ui.fill" -> {
                    log.debug("[{}] 执行 ui.fill 步骤", runId);
                    yield handleUiFill(runId, step, ctx, data);
                }
                case "ui.hover" -> {
                    log.debug("[{}] 执行 ui.hover 步骤", runId);
                    yield handleUiHover(runId, step, ctx);
                }
                case "ui.press" -> {
                    log.debug("[{}] 执行 ui.press 步骤", runId);
                    yield handleUiPress(runId, step, ctx);
                }
                case "ui.select" -> {
                    log.debug("[{}] 执行 ui.select 步骤", runId);
                    yield handleUiSelect(runId, step, ctx);
                }
                case "ui.wait_for" -> {
                    log.debug("[{}] 执行 ui.wait_for 步骤", runId);
                    yield handleUiWaitFor(runId, step, ctx);
                }
                case "ui.wait_for_url" -> {
                    log.debug("[{}] 执行 ui.wait_for_url 步骤", runId);
                    yield handleUiWaitForUrl(runId, step, ctx);
                }
                case "ui.screenshot" -> {
                    log.debug("[{}] 执行 ui.screenshot 步骤", runId);
                    yield handleUiScreenshot(runId, step, ctx);
                }
                case "ui.expect_visible" -> {
                    log.debug("[{}] 执行 ui.expect_visible 步骤", runId);
                    yield handleUiExpectVisible(runId, step, ctx);
                }
                case "ui.expect_text" -> {
                    log.debug("[{}] 执行 ui.expect_text 步骤", runId);
                    yield handleUiExpectText(runId, step, ctx);
                }
                case "net.expect_request" -> {
                    log.debug("[{}] 执行 net.expect_request 步骤", runId);
                    yield handleNetExpectRequest(runId, step, ctx);
                }
                default -> throw new ValidationException("不支持的 UI 步骤类型: " + stepType);
            };

            long timingMs = System.currentTimeMillis() - startTime;
            result.setTimingMs(timingMs);

            // 在步骤执行后自动截图
            try {
                String screenshotPath = ctx.takeScreenshot(runId, stepId);
                result.setScreenshot(screenshotPath);
                log.info("[{}] 步骤截图已保存: stepId={}, path={}", runId, stepId, screenshotPath);
            } catch (Exception e) {
                log.warn("[{}] 截图失败: stepId={}, error={}", runId, stepId, e.getMessage());
            }

            log.info("[{}] 步骤执行成功: stepId={}, status={}, timingMs={}",
                    runId, stepId, result.getStatus(), timingMs);
            return result;

        } catch (ValidationException e) {
            long timingMs = System.currentTimeMillis() - startTime;
            log.error("[{}] 步骤验证失败: stepId={}, error={}, timingMs={}",
                    runId, stepId, e.getMessage(), timingMs);
            return StepResult.builder()
                    .stepId(stepId)
                    .status(StepResult.StepStatus.FAIL)
                    .error(e.getMessage())
                    .timingMs(timingMs)
                    .build();
        } catch (Exception e) {
            long timingMs = System.currentTimeMillis() - startTime;
            log.error("[{}] 步骤执行异常: stepId={}, type={}, error={}, timingMs={}",
                    runId, stepId, stepType, e.getMessage(), timingMs, e);
            return StepResult.builder()
                    .stepId(stepId)
                    .status(StepResult.StepStatus.FAIL)
                    .error(e.getMessage())
                    .timingMs(timingMs)
                    .build();
        }
    }

    /**
     * 处理 ui.goto 步骤
     */
    private StepResult handleUiGoto(String runId, TestDsl.Step step, PlaywrightContext ctx,
                                     Map<String, Object> data) throws Exception {
        String url = step.getParamAsString("url");
        if (url == null) {
            throw new ValidationException("ui.goto 缺少 url 参数");
        }

        // 模板变量替换
        url = interpolateValue(url, data);

        // 处理相对 URL：如果 URL 以 / 开头且不是 //（协议相对），拼接项目 baseUrl
        if (url.startsWith("/") && !url.startsWith("//")) {
            String baseUrl = data != null && data.containsKey("__baseUrl__")
                    ? data.get("__baseUrl__").toString() : null;
            if (baseUrl != null) {
                url = baseUrl + url;
                log.info("[{}] 相对 URL 已拼接 baseUrl: {}", runId, url);
            } else {
                log.warn("[{}] URL 是相对路径但项目未配置 baseUrl: {}", runId, url);
            }
        }

        log.info("[{}] 导航到 URL: {}", runId, url);

        try {
            Page page = ctx.getPage();
            log.debug("[{}] Page 对象已获取，开始导航", runId);

            page.navigate(url);
            log.debug("[{}] navigate() 调用完成，等待页面加载", runId);

            page.waitForLoadState(LoadState.NETWORKIDLE);
            log.info("[{}] 页面加载完成，URL: {}", runId, url);

            // 启用 tracing（首次执行时）
            if (!ctx.isTracingStarted()) {
                log.debug("[{}] 开始 Playwright tracing", runId);
                ctx.startTracing(runId);
            }

            log.info("[{}] ui.goto 步骤成功: URL={}", runId, url);
            return StepResult.builder()
                    .stepId(step.getId())
                    .status(StepResult.StepStatus.PASS)
                    .assertionsPassed(1)
                    .build();
        } catch (Exception e) {
            log.error("[{}] ui.goto 步骤失败: URL={}, error={}", runId, url, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 处理 ui.click 步骤
     */
    private StepResult handleUiClick(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        Page page = ctx.getPage();

        // 优先尝试 element_ref 解析
        Locator locator = resolveLocatorFromStep(page, step, runId);
        if (locator != null) {
            log.info("[{}] 通过 element_ref 解析点击目标", runId);
            try {
                locator.click();
                return StepResult.builder()
                        .stepId(step.getId())
                        .status(StepResult.StepStatus.PASS)
                        .assertionsPassed(1)
                        .build();
            } catch (Exception e) {
                // element_ref 点击失败（如不可见），尝试降级到 selector
                String selector = step.getParamAsString("selector");
                if (selector != null) {
                    log.warn("[{}] element_ref 点击失败，降级到 selector: {}, error={}",
                            runId, selector, e.getMessage());
                } else {
                    throw e;
                }
            }
        }

        // 降级到 selector 解析
        String selector = step.getParamAsString("selector");
        if (selector == null) {
            throw new ValidationException("ui.click 缺少 selector 参数");
        }

        log.info("[{}] 执行点击操作: selector={}", runId, selector);

        try {
            String parsed = selectorParser.parseSelector(selector);
            log.debug("[{}] 解析后的选择器: {} -> {}", runId, selector, parsed);
            resolveSelector(page, parsed, runId).click();

            log.info("[{}] 点击操作成功: selector={}", runId, selector);
            return StepResult.builder()
                    .stepId(step.getId())
                    .status(StepResult.StepStatus.PASS)
                    .assertionsPassed(1)
                    .build();
        } catch (Exception e) {
            log.error("[{}] 点击操作失败: selector={}, error={}", runId, selector, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 处理 ui.fill 步骤
     */
    private StepResult handleUiFill(String runId, TestDsl.Step step, PlaywrightContext ctx,
                                     Map<String, Object> data) throws Exception {
        String value = step.getParamAsString("value");
        if (value == null) {
            throw new ValidationException("ui.fill 缺少 value 参数");
        }

        // 模板替换
        value = interpolateValue(value, data);

        Page page = ctx.getPage();

        // 优先尝试 element_ref 解析
        Locator locator = resolveLocatorFromStep(page, step, runId);
        if (locator != null) {
            log.info("[{}] 通过 element_ref 解析填充目标, value={}", runId, value);
            try {
                locator.fill(value);
                return StepResult.builder()
                        .stepId(step.getId())
                        .status(StepResult.StepStatus.PASS)
                        .assertionsPassed(1)
                        .build();
            } catch (Exception e) {
                // element_ref 填充失败（如不可见），尝试降级到 selector
                String selector = step.getParamAsString("selector");
                if (selector != null) {
                    log.warn("[{}] element_ref 填充失败，降级到 selector: {}, error={}",
                            runId, selector, e.getMessage());
                } else {
                    throw e;
                }
            }
        }

        // 降级到 selector 解析
        String selector = step.getParamAsString("selector");
        if (selector == null) {
            throw new ValidationException("ui.fill 缺少 selector 或 element_ref 参数");
        }

        String parsed = selectorParser.parseSelector(selector);

        if (selectorParser.isRoleSelector(parsed)) {
            resolveRoleLocator(page, parsed, runId).fill(value);
        } else if (selectorParser.isTextSelector(parsed)) {
            String text = selectorParser.extractTextFromSelector(parsed);
            boolean forceExact = selectorParser.isExactTextSelector(parsed);
            log.debug("[{}] 使用文本标签定位填充: text={}, forceExact={}", runId, text, forceExact);
            resolveLabelLocator(page, text, forceExact, runId).fill(value);
        } else {
            safeCssLocator(page, parsed, runId).fill(value);
        }

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.expect_visible 步骤
     */
    private StepResult handleUiExpectVisible(String runId, TestDsl.Step step, PlaywrightContext ctx)
            throws Exception {
        Page page = ctx.getPage();

        // 优先尝试 element_ref 解析
        Locator locator = resolveLocatorFromStep(page, step, runId);
        if (locator != null) {
            log.info("[{}] 通过 element_ref 解析可见性断言目标", runId);
            locator.waitFor();
            return StepResult.builder()
                    .stepId(step.getId())
                    .status(StepResult.StepStatus.PASS)
                    .assertionsPassed(1)
                    .build();
        }

        // 降级到 selector 解析
        String selector = step.getParamAsString("selector");
        if (selector == null) {
            throw new ValidationException("ui.expect_visible 缺少 selector 参数");
        }

        String parsed = selectorParser.parseSelector(selector);
        resolveSelector(page, parsed, runId).waitFor();

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.expect_text 步骤
     */
    private StepResult handleUiExpectText(String runId, TestDsl.Step step, PlaywrightContext ctx)
            throws Exception {
        String text = step.getParamAsString("text");
        if (text == null) {
            throw new ValidationException("ui.expect_text 缺少 text 参数");
        }

        Page page = ctx.getPage();
        String pageContent = page.content();

        if (!pageContent.contains(text)) {
            throw new ExecutionException("期望的文本未找到: " + text);
        }

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 net.expect_request 步骤
     */
    private StepResult handleNetExpectRequest(String runId, TestDsl.Step step, PlaywrightContext ctx)
            throws Exception {
        Map<String, Object> match = step.getParamAsMap("match");
        Map<String, Object> assertMap = step.getParamAsMap("assert");

        if (match == null) {
            throw new ValidationException("net.expect_request 缺少 match 参数");
        }

        // 简单实现：在后续 API 执行时检查
        // TODO: 完整实现网络请求监听和匹配

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.hover 步骤
     */
    private StepResult handleUiHover(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        Page page = ctx.getPage();

        // 优先尝试 element_ref 解析
        Locator locator = resolveLocatorFromStep(page, step, runId);
        if (locator != null) {
            log.info("[{}] 通过 element_ref 解析 hover 目标", runId);
            try {
                locator.hover();
                return StepResult.builder()
                        .stepId(step.getId())
                        .status(StepResult.StepStatus.PASS)
                        .assertionsPassed(1)
                        .build();
            } catch (Exception e) {
                String selector = step.getParamAsString("selector");
                if (selector != null) {
                    log.warn("[{}] element_ref hover 失败，降级到 selector: {}, error={}",
                            runId, selector, e.getMessage());
                } else {
                    throw e;
                }
            }
        }

        // 降级到 selector 解析
        String selector = step.getParamAsString("selector");
        if (selector == null) {
            throw new ValidationException("ui.hover 缺少 selector 参数");
        }

        String parsed = selectorParser.parseSelector(selector);
        resolveSelector(page, parsed, runId).hover();

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.press 步骤
     */
    private StepResult handleUiPress(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        String key = step.getParamAsString("key");
        if (key == null) {
            key = step.getParamAsString("value");
        }
        if (key == null) {
            throw new ValidationException("ui.press 缺少 key 或 value 参数");
        }

        Page page = ctx.getPage();
        log.info("[{}] 执行按键操作: key={}", runId, key);
        page.keyboard().press(key);

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.select 步骤
     */
    private StepResult handleUiSelect(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        String value = step.getParamAsString("value");
        if (value == null) {
            throw new ValidationException("ui.select 缺少 value 参数");
        }

        Page page = ctx.getPage();

        // 优先尝试 element_ref 解析
        Locator locator = resolveLocatorFromStep(page, step, runId);
        if (locator != null) {
            log.info("[{}] 通过 element_ref 解析 select 目标, value={}", runId, value);
            try {
                locator.selectOption(value);
                return StepResult.builder()
                        .stepId(step.getId())
                        .status(StepResult.StepStatus.PASS)
                        .assertionsPassed(1)
                        .build();
            } catch (Exception e) {
                String selector = step.getParamAsString("selector");
                if (selector != null) {
                    log.warn("[{}] element_ref select 失败，降级到 selector: {}, error={}",
                            runId, selector, e.getMessage());
                } else {
                    throw e;
                }
            }
        }

        // 降级到 selector 解析
        String selector = step.getParamAsString("selector");
        if (selector == null) {
            throw new ValidationException("ui.select 缺少 selector 参数");
        }

        String parsed = selectorParser.parseSelector(selector);
        log.info("[{}] 执行选择操作: selector={}, value={}", runId, selector, value);
        resolveSelector(page, parsed, runId).selectOption(value);

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.wait_for 步骤
     */
    private StepResult handleUiWaitFor(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        Page page = ctx.getPage();

        // 如果有 element_ref 或 selector，等待元素出现
        Locator locator = resolveLocatorFromStep(page, step, runId);
        if (locator != null) {
            log.info("[{}] 等待元素出现 (element_ref)", runId);
            locator.waitFor();
            return StepResult.builder()
                    .stepId(step.getId())
                    .status(StepResult.StepStatus.PASS)
                    .assertionsPassed(1)
                    .build();
        }

        String selector = step.getParamAsString("selector");
        if (selector != null) {
            String parsed = selectorParser.parseSelector(selector);
            log.info("[{}] 等待元素出现: selector={}", runId, selector);
            resolveSelector(page, parsed, runId).waitFor();
            return StepResult.builder()
                    .stepId(step.getId())
                    .status(StepResult.StepStatus.PASS)
                    .assertionsPassed(1)
                    .build();
        }

        // 无元素目标时，等待网络空闲
        log.info("[{}] 等待网络空闲 (networkidle)", runId);
        page.waitForLoadState(LoadState.NETWORKIDLE);

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.screenshot 步骤（每步已自动截图，此处为空操作）
     */
    private StepResult handleUiScreenshot(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        log.info("[{}] 执行 screenshot 步骤（截图将在步骤后自动完成）", runId);
        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 处理 ui.wait_for_url 步骤
     * 等待页面 URL 包含指定文本（用于登录跳转、页面导航等场景）
     *
     * 参数：
     * - url_contains: URL 中需要包含的文本片段
     * - timeout_ms: 可选超时（默认使用全局 timeout）
     */
    private StepResult handleUiWaitForUrl(String runId, TestDsl.Step step, PlaywrightContext ctx) throws Exception {
        String urlContains = step.getParamAsString("url_contains");
        if (urlContains == null) {
            urlContains = step.getParamAsString("value");
        }
        if (urlContains == null) {
            throw new ValidationException("ui.wait_for_url 缺少 url_contains 或 value 参数");
        }

        // 自定义超时
        Object timeoutObj = step.getParams() != null ? step.getParams().get("timeout_ms") : null;
        int waitTimeout = timeout;
        if (timeoutObj instanceof Number n) {
            waitTimeout = n.intValue();
        }

        Page page = ctx.getPage();
        String targetPattern = urlContains;
        log.info("[{}] 等待 URL 包含: pattern='{}', timeout={}ms", runId, targetPattern, waitTimeout);

        try {
            page.waitForURL("**/*" + targetPattern + "*",
                    new Page.WaitForURLOptions().setTimeout(waitTimeout));
            log.info("[{}] URL 匹配成功: pattern='{}', currentUrl='{}'", runId, targetPattern, page.url());
        } catch (Exception e) {
            // waitForURL 不支持 contains 模式时，降级为轮询
            log.debug("[{}] waitForURL 失败，降级为轮询模式: {}", runId, e.getMessage());
            long deadline = System.currentTimeMillis() + waitTimeout;
            boolean matched = false;
            while (System.currentTimeMillis() < deadline) {
                if (page.url().contains(targetPattern)) {
                    matched = true;
                    break;
                }
                page.waitForTimeout(500); // 每 500ms 检查一次
            }
            if (!matched) {
                throw new ExecutionException(
                        "等待 URL 超时: 期望包含 '" + targetPattern + "', 当前 URL: " + page.url());
            }
            log.info("[{}] URL 轮询匹配成功: pattern='{}', currentUrl='{}'", runId, targetPattern, page.url());
        }

        // URL 匹配后等待页面稳定
        page.waitForLoadState(LoadState.NETWORKIDLE);

        return StepResult.builder()
                .stepId(step.getId())
                .status(StepResult.StepStatus.PASS)
                .assertionsPassed(1)
                .build();
    }

    /**
     * 模板变量替换
     */
    private String interpolateValue(String template, Map<String, Object> data) {
        String result = template;
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            String placeholder = "{{" + entry.getKey() + "}}";
            result = result.replace(placeholder, entry.getValue().toString());
        }
        return result;
    }

    /**
     * 从步骤参数中解析 element_ref，通过 ElementRegistry 获取 LocatorChain，
     * 按优先级尝试每个 locator 策略，返回第一个匹配的 Locator。
     *
     * @return 解析成功返回 Locator，无 element_ref 参数时返回 null
     */
    private Locator resolveLocatorFromStep(Page page, TestDsl.Step step, String runId) {
        String elementRef = step.getParamAsString("element_ref");
        if (elementRef == null) return null;

        String snapshotRef = step.getParamAsString("snapshot_ref");

        try {
            LocatorChain chain = elementRegistry.resolveLocatorChain(elementRef, snapshotRef);
            if (chain == null || chain.isEmpty()) {
                log.warn("[{}] element_ref 解析返回空 LocatorChain: elementRef={}", runId, elementRef);
                return null;
            }

            Locator firstFound = null;  // 记录第一个存在的 locator（即使不可见）

            // 按优先级尝试每个 locator entry，优先选择可见的
            for (LocatorChain.LocatorEntry entry : chain.getEntries()) {
                try {
                    Locator locator = resolveLocatorEntry(page, entry);
                    int count = locator.count();
                    if (count > 0) {
                        // 始终使用 first() 避免 strict mode violation（防止 count() 和后续操作之间出现弹窗导致元素数变化）
                        Locator target = locator.first();
                        if (count > 1) {
                            log.warn("[{}] element_ref 策略 {} 匹配到 {} 个元素，使用第一个: elementRef={}",
                                    runId, entry.getStrategy(), count, elementRef);
                        }
                        // 检查元素是否可见
                        if (target.isVisible()) {
                            log.info("[{}] element_ref 解析成功（可见）: elementRef={}, strategy={}, value={}",
                                    runId, elementRef, entry.getStrategy(), entry.getValue());
                            return target;
                        }
                        // 记录第一个存在但不可见的 locator
                        if (firstFound == null) {
                            log.debug("[{}] element_ref 元素存在但不可见: strategy={}, value={}",
                                    runId, entry.getStrategy(), entry.getValue());
                            firstFound = target;
                        }
                    }
                } catch (Exception e) {
                    log.debug("[{}] LocatorEntry 策略失败，尝试下一个: strategy={}, error={}",
                            runId, entry.getStrategy(), e.getMessage());
                }
            }

            // 如果所有 locator 都不可见，返回 null 以降级到 selector
            if (firstFound != null) {
                log.warn("[{}] element_ref 所有匹配元素均不可见，降级到 selector: elementRef={}", runId, elementRef);
            } else {
                log.warn("[{}] element_ref 所有 locator 策略均失败，降级到 selector: elementRef={}", runId, elementRef);
            }
            return null;

        } catch (Exception e) {
            log.warn("[{}] element_ref 解析异常，降级到 selector: elementRef={}, error={}",
                    runId, elementRef, e.getMessage());
            return null;
        }
    }

    /**
     * 将单个 LocatorEntry 转换为 Playwright Locator
     */
    private Locator resolveLocatorEntry(Page page, LocatorChain.LocatorEntry entry) {
        return switch (entry.getStrategy()) {
            case "data-testid" -> page.locator("[data-testid=\"" + entry.getValue() + "\"]");
            case "id" -> page.locator("[id=\"" + entry.getValue() + "\"]");
            case "role+name" -> {
                if (entry.getPlaywrightSelector() != null) {
                    yield page.locator(entry.getPlaywrightSelector());
                }
                yield page.getByRole(com.microsoft.playwright.options.AriaRole.TEXTBOX);
            }
            case "label" -> page.getByLabel(entry.getValue());
            case "name" -> page.locator("[name=\"" + entry.getValue() + "\"]");
            case "placeholder" -> page.locator("[placeholder=\"" + entry.getValue() + "\"]");
            case "css" -> page.locator(entry.getValue());
            case "text_exact" -> page.getByText(entry.getValue(), new Page.GetByTextOptions().setExact(true)).first();
            case "text" -> page.getByText(entry.getValue()).first();
            default -> {
                if (entry.getPlaywrightSelector() != null) {
                    yield page.locator(entry.getPlaywrightSelector());
                }
                throw new ExecutionException("未知的 locator strategy: " + entry.getStrategy());
            }
        };
    }

    /**
     * 安全 CSS/XPath 定位器：当选择器匹配到多个元素时，自动使用 .first() 避免 strict mode violation。
     * 同时优先选择可见元素。
     *
     * @param page   Playwright 页面对象
     * @param parsed 解析后的选择器
     * @param runId  运行 ID（用于日志）
     * @return 安全的 Locator（唯一或 first()）
     */
    private Locator resolveSelector(Page page, String parsed, String runId) {
        if (selectorParser.isRoleSelector(parsed)) {
            return resolveRoleLocator(page, parsed, runId);
        } else if (selectorParser.isTextSelector(parsed)) {
            String text = selectorParser.extractTextFromSelector(parsed);
            boolean forceExact = selectorParser.isExactTextSelector(parsed);
            return resolveTextLocator(page, text, forceExact, runId);
        } else {
            return safeCssLocator(page, parsed, runId);
        }
    }

    /**
     * 角色定位器：通过 Playwright getByRole() 精确定位元素
     * 格式: role:button:提交 → page.getByRole(BUTTON, {name: "提交"})
     */
    private Locator resolveRoleLocator(Page page, String parsed, String runId) {
        String role = selectorParser.extractRoleFromSelector(parsed);
        String name = selectorParser.extractRoleNameFromSelector(parsed);

        com.microsoft.playwright.options.AriaRole ariaRole = mapToAriaRole(role);
        if (ariaRole == null) {
            log.warn("[{}] 未知的 ARIA role: {}，降级为 CSS 选择器", runId, role);
            return safeCssLocator(page, "[role=\"" + role + "\"]", runId);
        }

        Locator locator;
        if (name != null && !name.isEmpty()) {
            locator = page.getByRole(ariaRole, new Page.GetByRoleOptions().setName(name));
        } else {
            locator = page.getByRole(ariaRole);
        }

        int count = locator.count();
        if (count == 0) {
            log.warn("[{}] role 选择器无匹配: role={}, name={}", runId, role, name);
            return locator;
        }
        if (count == 1) {
            log.debug("[{}] role 选择器精确匹配: role={}, name={}", runId, role, name);
            return locator.first();
        }
        // 多个匹配时优先选可见的第一个
        try {
            List<Locator> allMatches = locator.all();
            for (Locator match : allMatches) {
                try {
                    if (match.isVisible()) {
                        log.warn("[{}] role 选择器匹配到 {} 个元素，使用第一个可见元素: role={}, name={}",
                                runId, count, role, name);
                        return match;
                    }
                } catch (Exception ignore) {}
            }
        } catch (Exception e) {
            log.debug("[{}] role 可见性检查异常: {}", runId, e.getMessage());
        }
        log.warn("[{}] role 选择器匹配到 {} 个元素，使用 first(): role={}, name={}",
                runId, count, role, name);
        return locator.first();
    }

    /**
     * 将字符串角色名映射为 Playwright AriaRole 枚举
     */
    private com.microsoft.playwright.options.AriaRole mapToAriaRole(String role) {
        if (role == null) return null;
        return switch (role.toLowerCase()) {
            case "button" -> com.microsoft.playwright.options.AriaRole.BUTTON;
            case "link" -> com.microsoft.playwright.options.AriaRole.LINK;
            case "textbox" -> com.microsoft.playwright.options.AriaRole.TEXTBOX;
            case "checkbox" -> com.microsoft.playwright.options.AriaRole.CHECKBOX;
            case "radio" -> com.microsoft.playwright.options.AriaRole.RADIO;
            case "combobox" -> com.microsoft.playwright.options.AriaRole.COMBOBOX;
            case "listbox" -> com.microsoft.playwright.options.AriaRole.LISTBOX;
            case "option" -> com.microsoft.playwright.options.AriaRole.OPTION;
            case "tab" -> com.microsoft.playwright.options.AriaRole.TAB;
            case "dialog" -> com.microsoft.playwright.options.AriaRole.DIALOG;
            case "heading" -> com.microsoft.playwright.options.AriaRole.HEADING;
            case "menuitem" -> com.microsoft.playwright.options.AriaRole.MENUITEM;
            case "cell" -> com.microsoft.playwright.options.AriaRole.CELL;
            case "row" -> com.microsoft.playwright.options.AriaRole.ROW;
            case "table" -> com.microsoft.playwright.options.AriaRole.TABLE;
            case "navigation" -> com.microsoft.playwright.options.AriaRole.NAVIGATION;
            default -> null;
        };
    }

    /**
     * 安全 CSS/XPath 定位器：当选择器匹配到多个元素时，自动使用 .first() 避免 strict mode violation。
     * 同时优先选择可见元素。
     *
     * @param page   Playwright 页面对象
     * @param parsed 解析后的选择器
     * @param runId  运行 ID（用于日志）
     * @return 安全的 Locator（唯一或 first()）
     */
    private Locator safeCssLocator(Page page, String parsed, String runId) {
        Locator locator = page.locator(parsed);
        try {
            int count = locator.count();
            if (count == 0) {
                // 精确匹配无结果，尝试模糊匹配降级
                String fuzzy = toFuzzyAttributeSelector(parsed);
                if (fuzzy != null) {
                    Locator fuzzyLocator = page.locator(fuzzy);
                    int fuzzyCount = fuzzyLocator.count();
                    if (fuzzyCount > 0) {
                        log.warn("[{}] 精确选择器无匹配，降级为模糊匹配: '{}' -> '{}' (匹配 {} 个)",
                                runId, parsed, fuzzy, fuzzyCount);
                        if (fuzzyCount == 1) return fuzzyLocator.first();
                        return fuzzyLocator.first();
                    }
                }
                return locator;
            }
            if (count == 1) {
                // 使用 first() 防止后续操作时弹窗出现导致元素数变为 2 的竞态条件
                return locator.first();
            }
            // 多个匹配：遍历找可见的
            try {
                List<Locator> allMatches = locator.all();
                for (Locator match : allMatches) {
                    try {
                        if (match.isVisible()) {
                            log.warn("[{}] selector 匹配到 {} 个元素，使用第一个可见元素: selector='{}'",
                                    runId, count, parsed);
                            return match;
                        }
                    } catch (Exception ignore) {}
                }
            } catch (Exception e) {
                log.debug("[{}] 可见性检查异常: {}", runId, e.getMessage());
            }
            // 全部不可见时取第一个
            log.warn("[{}] selector 匹配到 {} 个元素（均不可见），使用 first(): selector='{}'",
                    runId, count, parsed);
            return locator.first();
        } catch (Exception e) {
            // count() 可能超时，使用 first() 防止 strict mode
            log.debug("[{}] safeCssLocator count 检查失败，使用 first(): error={}", runId, e.getMessage());
            return locator.first();
        }
    }

    /**
     * 将精确属性选择器转为模糊匹配（*=）选择器
     * 例：[placeholder="请输入 Mock 名称"] → [placeholder*="Mock 名称"]
     *     [placeholder="/api/mock"] → [placeholder*="/api/mock"]
     * 仅对 [attr="value"] 格式生效，已经是 *= ^= $= 等操作符的不处理
     */
    private String toFuzzyAttributeSelector(String selector) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(.*\\[\\s*[\\w-]+)(=)(\"[^\"]+\".*)$")
                .matcher(selector);
        if (m.matches()) {
            return m.group(1) + "*" + m.group(2) + m.group(3);
        }
        return null;
    }

    /**
     * 智能文本定位器：精确匹配优先，失败后降级到子串匹配 + first()
     * 解决 Playwright strict mode violation（getByText 默认子串匹配导致匹配多个元素）
     *
     * @param page       Playwright 页面对象
     * @param text       要匹配的文本
     * @param forceExact 是否强制精确匹配（text_exact= 选择器时为 true）
     * @param runId      运行 ID（用于日志）
     * @return 定位到的 Locator
     */
    private Locator resolveTextLocator(Page page, String text, boolean forceExact, String runId) {
        // 策略1：先尝试精确匹配
        Locator exactLocator = page.getByText(text, new Page.GetByTextOptions().setExact(true));
        int exactCount = exactLocator.count();

        if (exactCount == 1) {
            log.debug("[{}] 文本精确匹配成功: text='{}', count=1", runId, text);
            // 始终使用 first() 避免时序竞争：count() 时为 1，click() 时可能变为 2（如弹窗出现）
            return exactLocator.first();
        }

        if (exactCount > 1) {
            // 多个精确匹配：多级消歧策略
            log.info("[{}] 文本精确匹配到 {} 个元素，开始消歧: text='{}'", runId, exactCount, text);

            // 策略A：排除弹窗/对话框标题元素（如 .el-dialog__title, .ant-modal-title）
            // 注意：locator.locator(css) 搜索后代而非过滤自身，所以使用 all() + evaluate 手动过滤
            try {
                List<Locator> allMatches = exactLocator.all();
                List<Locator> nonDialogMatches = new java.util.ArrayList<>();
                for (Locator match : allMatches) {
                    try {
                        String classList = match.evaluate("el => el.className || ''").toString();
                        if (!classList.contains("el-dialog__title")
                                && !classList.contains("ant-modal-title")
                                && !classList.contains("dialog-title")
                                && !classList.contains("modal-title")) {
                            nonDialogMatches.add(match);
                        }
                    } catch (Exception e) {
                        nonDialogMatches.add(match); // 无法判断时保留
                    }
                }
                if (nonDialogMatches.size() == 1) {
                    log.info("[{}] 排除弹窗标题后缩小为 1 个元素: text='{}'", runId, text);
                    return nonDialogMatches.get(0);
                }
                if (nonDialogMatches.size() > 1) {
                    log.debug("[{}] 排除弹窗标题后仍有 {} 个匹配，继续消歧: text='{}'",
                            runId, nonDialogMatches.size(), text);
                }
            } catch (Exception e) {
                log.debug("[{}] 策略A（排除弹窗标题）执行异常: {}", runId, e.getMessage());
            }

            // 策略B：优先尝试按钮角色缩小范围
            Locator buttonLocator = page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                    new Page.GetByRoleOptions().setName(text));
            if (buttonLocator.count() == 1) {
                log.info("[{}] 文本精确匹配到 {} 个元素，通过 getByRole(BUTTON) 缩小为 1 个: text='{}'",
                        runId, exactCount, text);
                return buttonLocator.first();
            }

            // 策略C：尝试 link 角色
            Locator linkLocator = page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
                    new Page.GetByRoleOptions().setName(text));
            if (linkLocator.count() == 1) {
                log.info("[{}] 文本精确匹配到 {} 个元素，通过 getByRole(LINK) 缩小为 1 个: text='{}'",
                        runId, exactCount, text);
                return linkLocator.first();
            }

            // 策略D：遍历所有匹配元素，取第一个可见的非弹窗标题元素
            try {
                List<Locator> allMatches = exactLocator.all();
                // 优先：可见 + 非标题
                for (Locator match : allMatches) {
                    try {
                        if (match.isVisible()) {
                            String classList = match.evaluate("el => el.className || ''").toString();
                            if (!classList.contains("el-dialog__title")
                                    && !classList.contains("ant-modal-title")) {
                                log.warn("[{}] 使用第一个可见非标题元素: text='{}'", runId, text);
                                return match;
                            }
                        }
                    } catch (Exception ignore) {}
                }
                // 降级：任意可见元素
                for (Locator match : allMatches) {
                    try {
                        if (match.isVisible()) {
                            log.warn("[{}] 非标题元素均不可见，使用第一个可见元素: text='{}'", runId, text);
                            return match;
                        }
                    } catch (Exception ignore) {}
                }
            } catch (Exception e) {
                log.debug("[{}] 策略D 执行异常: {}", runId, e.getMessage());
            }

            log.warn("[{}] 文本精确匹配到 {} 个元素，所有消歧策略失败，使用 first(): text='{}'",
                    runId, exactCount, text);
            return exactLocator.first();
        }

        // exactCount == 0：精确匹配无结果
        if (forceExact) {
            // 强制精确模式下不降级，直接返回（让 Playwright 抛出合适的错误）
            log.warn("[{}] 文本精确匹配无结果，强制精确模式不降级: text='{}'", runId, text);
            return exactLocator;
        }

        // 策略2：降级到子串匹配
        log.info("[{}] 文本精确匹配无结果，降级到子串匹配: text='{}'", runId, text);
        Locator fuzzyLocator = page.getByText(text);
        int fuzzyCount = fuzzyLocator.count();

        if (fuzzyCount == 1) {
            log.debug("[{}] 文本子串匹配成功: text='{}', count=1", runId, text);
            // 始终使用 first() 避免竞态条件：count() 时为 1，后续操作时弹窗出现导致变为 2
            return fuzzyLocator.first();
        }

        if (fuzzyCount > 1) {
            // 子串匹配到多个，取第一个并警告
            log.warn("[{}] 文本子串匹配到 {} 个元素，使用 first(): text='{}'", runId, fuzzyCount, text);
            return fuzzyLocator.first();
        }

        // fuzzyCount == 0：完全无匹配，返回原始 locator 让 Playwright 报错
        log.warn("[{}] 文本选择器未匹配到任何元素: text='{}'", runId, text);
        return fuzzyLocator;
    }

    /**
     * 智能标签定位器：精确匹配优先，失败后降级（用于 ui.fill 的 getByLabel）
     *
     * @param page       Playwright 页面对象
     * @param text       标签文本
     * @param forceExact 是否强制精确匹配
     * @param runId      运行 ID（用于日志）
     * @return 定位到的 Locator
     */
    private Locator resolveLabelLocator(Page page, String text, boolean forceExact, String runId) {
        // 策略1：先尝试精确匹配
        Locator exactLocator = page.getByLabel(text, new Page.GetByLabelOptions().setExact(true));
        int exactCount = exactLocator.count();

        if (exactCount == 1) {
            log.debug("[{}] 标签精确匹配成功: label='{}', count=1", runId, text);
            return exactLocator.first();
        }

        if (exactCount > 1) {
            log.warn("[{}] 标签精确匹配到 {} 个元素，使用 first(): label='{}'", runId, exactCount, text);
            return exactLocator.first();
        }

        // exactCount == 0：精确匹配无结果
        if (forceExact) {
            log.warn("[{}] 标签精确匹配无结果，强制精确模式不降级: label='{}'", runId, text);
            return exactLocator;
        }

        // 策略2：降级到子串匹配
        log.info("[{}] 标签精确匹配无结果，降级到子串匹配: label='{}'", runId, text);
        Locator fuzzyLocator = page.getByLabel(text);
        int fuzzyCount = fuzzyLocator.count();

        if (fuzzyCount == 1) {
            log.debug("[{}] 标签子串匹配成功: label='{}', count=1", runId, text);
            return fuzzyLocator.first();
        }

        if (fuzzyCount > 1) {
            log.warn("[{}] 标签子串匹配到 {} 个元素，使用 first(): label='{}'", runId, fuzzyCount, text);
            return fuzzyLocator.first();
        }

        log.warn("[{}] 标签选择器未匹配到任何元素: label='{}'", runId, text);
        return fuzzyLocator;
    }

    /**
     * 获取或创建 Playwright 上下文
     */
    private PlaywrightContext getOrCreateContext(String runId) throws Exception {
        return contextMap.computeIfAbsent(runId, key -> {
            try {
                log.info("[{}] 创建新的 Playwright 上下文: headless={}, timeout={}ms", key, headless, timeout);
                PlaywrightContext ctx = new UIExecutor.PlaywrightContext(key, headless, timeout);
                log.info("[{}] Playwright 上下文创建成功", key);
                return ctx;
            } catch (Exception e) {
                log.error("[{}] 创建 Playwright 上下文失败: {}", key, e.getMessage(), e);
                throw new ExecutionException("无法创建 Playwright 上下文: " + e.getMessage(), e);
            }
        });
    }

    /**
     * 关闭 Playwright 上下文并生成 trace
     */
    public void closeContext(String runId) throws Exception {
        PlaywrightContext ctx = contextMap.remove(runId);
        if (ctx != null) {
            ctx.close(runId);
        }
    }

    /**
     * 获取指定 runId 的 Playwright Page 对象
     * 用于 AssertionExecutor 在步骤执行后运行断言
     *
     * @return Page 对象，如果上下文不存在返回 null
     */
    public Page getPage(String runId) {
        PlaywrightContext ctx = contextMap.get(runId);
        return ctx != null ? ctx.getPage() : null;
    }

    /**
     * 内部 Playwright 上下文包装类
     */
    @Slf4j
    public static class PlaywrightContext {
        private Playwright playwright;
        private Browser browser;
        private BrowserContext context;
        private Page page;
        private boolean tracingStarted = false;
        private final ArtifactPathUtil pathUtil = new ArtifactPathUtil();

        public PlaywrightContext(String runId, boolean headless, int timeout) throws Exception {
            log.info("[{}] 开始初始化 Playwright 上下文", runId);

            try {
                log.debug("[{}] 创建 Playwright 实例", runId);
                playwright = Playwright.create();
                log.debug("[{}] Playwright 实例创建成功", runId);

                log.debug("[{}] 启动 Chromium 浏览器: headless={}", runId, headless);
                browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                        .setHeadless(headless));
                log.info("[{}] Chromium 浏览器启动成功", runId);

                log.debug("[{}] 创建浏览器上下文", runId);
                context = browser.newContext();
                log.debug("[{}] 浏览器上下文创建成功", runId);

                log.debug("[{}] 创建新页面", runId);
                page = context.newPage();
                log.info("[{}] 新页面创建成功", runId);

                log.debug("[{}] 设置页面超时时间: {}ms", runId, timeout);
                page.setDefaultTimeout(timeout);

                log.info("[{}] Playwright 上下文初始化完成", runId);
            } catch (Exception e) {
                log.error("[{}] Playwright 初始化失败: {}", runId, e.getMessage(), e);
                // 初始化失败时清理已创建的资源
                closeQuietly(runId);
                throw e;
            }
        }

        public Page getPage() {
            return page;
        }

        public boolean isTracingStarted() {
            return tracingStarted;
        }

        public void startTracing(String runId) throws Exception {
            context.tracing().start(new Tracing.StartOptions()
                    .setScreenshots(true)
                    .setSnapshots(true));
            tracingStarted = true;
        }

        /**
         * 对当前页面进行截图并保存到文件
         */
        public String takeScreenshot(String runId, String stepId) throws Exception {
            try {
                String screenshotDir = pathUtil.getScreenshotDir(runId);
                Files.createDirectories(Paths.get(screenshotDir));
                String filename = String.format("%s_%s_%d.png", runId, stepId, System.currentTimeMillis());
                String screenshotPath = screenshotDir + "/" + filename;

                page.screenshot(new Page.ScreenshotOptions().setPath(Paths.get(screenshotPath)));
                log.debug("截图已保存: {}", screenshotPath);
                return screenshotPath;
            } catch (Exception e) {
                log.error("截图失败: runId={}, stepId={}, error={}", runId, stepId, e.getMessage());
                throw e;
            }
        }

        public void close(String runId) throws Exception {
            if (tracingStarted) {
                String traceDir = pathUtil.getTraceDir(runId);
                Files.createDirectories(Paths.get(traceDir));
                String tracePath = traceDir + "/trace.zip";
                context.tracing().stop(new Tracing.StopOptions().setPath(Paths.get(tracePath)));
                log.info("Trace 已保存到: {}", tracePath);
            }

            if (page != null) page.close();
            if (context != null) context.close();
            if (browser != null) browser.close();
            if (playwright != null) playwright.close();
        }

        /**
         * 静默关闭所有已创建的资源（用于初始化失败时的清理）
         */
        private void closeQuietly(String runId) {
            try { if (page != null) page.close(); } catch (Exception e) { log.debug("[{}] 清理 page 失败", runId); }
            try { if (context != null) context.close(); } catch (Exception e) { log.debug("[{}] 清理 context 失败", runId); }
            try { if (browser != null) browser.close(); } catch (Exception e) { log.debug("[{}] 清理 browser 失败", runId); }
            try { if (playwright != null) playwright.close(); } catch (Exception e) { log.debug("[{}] 清理 playwright 失败", runId); }
        }
    }

    @Override
    public void cleanup(String runId) throws Exception {
        closeContext(runId);
    }
}
