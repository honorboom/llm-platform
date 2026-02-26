package com.llm.testplatform.dsl;

import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.playwright.PlaywrightContextInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * DSL 编译器 - 将 DSL 定义编译为 Playwright 可执行步骤
 *
 * 职责：
 * 1. 验证 DSL 结构和语义
 * 2. 解析 DSL 步骤并转换为 Playwright 调用
 * 3. 执行测试步骤并收集结果
 * 4. 处理错误和重试逻辑
 */
@Component
@Slf4j
public class DslCompiler {

    /**
     * 编译并执行 DSL 测试用例
     *
     * @param testCase DSL 测试用例定义
     * @param context Playwright 浏览器上下文
     * @param runId 运行 ID
     * @return 执行结果
     */
    public DslExecutionResult execute(DslSchema.TestCase testCase,
                                       PlaywrightContextInfo context,
                                       String runId) throws ExecutionException {

        log.info("[{}] 开始执行 DSL 测试用例: testId={}, name={}", runId, testCase.getId(), testCase.getName());

        // 验证 DSL
        try {
            DslValidator.validate(testCase);
            log.debug("[{}] DSL 验证通过", runId);
        } catch (ValidationException e) {
            log.error("[{}] DSL 验证失败: {}", runId, e.getMessage());
            throw new ExecutionException("DSL 验证失败: " + e.getMessage(), e);
        }

        DslExecutionResult result = new DslExecutionResult();
        result.setTestCaseId(testCase.getId());
        result.setTestCaseName(testCase.getName());
        result.setStatus(DslExecutionResult.ExecutionStatus.RUNNING);

        try {
            // 执行前置条件
            if (testCase.getPreconditions() != null && !testCase.getPreconditions().isEmpty()) {
                log.debug("[{}] 执行前置条件", runId);
                for (DslSchema.Precondition precondition : testCase.getPreconditions()) {
                    executePrecondition(precondition, context, runId);
                }
            }

            // 执行测试步骤
            int stepCount = 0;
            int passedCount = 0;

            for (DslSchema.Step step : testCase.getSteps()) {
                stepCount++;
                log.info("[{}] 执行步骤 {}/{}: type={}, id={}", runId, stepCount, testCase.getSteps().size(),
                        step.getType(), step.getId());

                try {
                    executeStep(step, context, runId, result);
                    passedCount++;
                    log.info("[{}] 步骤执行成功: {}", runId, step.getId());
                } catch (ExecutionException e) {
                    log.error("[{}] 步骤执行失败: {}", runId, step.getId(), e);

                    // 根据步骤配置决定是否继续
                    if (step.getRetry() != null && step.getRetry().getOnlyOnFlakyErrors() != null
                        && !step.getRetry().getOnlyOnFlakyErrors()) {
                        log.error("[{}] 步骤配置要求停止执行，中止测试", runId);
                        result.setStatus(DslExecutionResult.ExecutionStatus.FAILED);
                        result.setError(e.getMessage());
                        throw e;
                    }
                    // 否则继续执行下一步
                }
            }

            // 执行后置条件
            if (testCase.getPostconditions() != null && !testCase.getPostconditions().isEmpty()) {
                log.debug("[{}] 执行后置条件", runId);
                for (DslSchema.Postcondition postcondition : testCase.getPostconditions()) {
                    executePostcondition(postcondition, context, runId);
                }
            }

            result.setStatus(DslExecutionResult.ExecutionStatus.PASSED);
            result.setStepsTotal(stepCount);
            result.setStepsPassed(passedCount);
            log.info("[{}] DSL 测试用例执行完成: 总步骤数={}, 通过数={}", runId, stepCount, passedCount);

        } catch (Exception e) {
            log.error("[{}] DSL 测试用例执行异常", runId, e);
            result.setStatus(DslExecutionResult.ExecutionStatus.FAILED);
            result.setError(e.getMessage());
            throw new ExecutionException("DSL 测试用例执行失败: " + e.getMessage(), e);
        }

        return result;
    }

    /**
     * 执行单个步骤
     */
    private void executeStep(DslSchema.Step step,
                            PlaywrightContextInfo context,
                            String runId,
                            DslExecutionResult result) throws ExecutionException {

        String stepType = step.getType();

        try {
            switch (stepType) {
                case "ui.goto":
                    handleGoto(step, context, runId);
                    break;
                case "ui.click":
                    handleClick(step, context, runId);
                    break;
                case "ui.fill":
                    handleFill(step, context, runId);
                    break;
                case "ui.select":
                    handleSelect(step, context, runId);
                    break;
                case "ui.expect_visible":
                    handleExpectVisible(step, context, runId);
                    break;
                case "ui.expect_text":
                    handleExpectText(step, context, runId);
                    break;
                case "ui.expect_enabled":
                    handleExpectEnabled(step, context, runId);
                    break;
                case "ui.wait_for":
                    handleWaitFor(step, context, runId);
                    break;
                case "ui.wait_for_url":
                    handleWaitForUrl(step, context, runId);
                    break;
                case "ui.screenshot":
                    handleScreenshot(step, context, runId);
                    break;
                case "ui.hover":
                    handleHover(step, context, runId);
                    break;
                case "ui.press":
                    handlePress(step, context, runId);
                    break;
                case "ui.drag":
                    handleDrag(step, context, runId);
                    break;
                default:
                    throw new ValidationException("不支持的步骤类型: " + stepType);
            }

            // 记录步骤结果
            DslExecutionResult.StepResult stepResult = new DslExecutionResult.StepResult();
            stepResult.setStepId(step.getId());
            stepResult.setType(stepType);
            stepResult.setStatus("PASSED");
            result.getStepResults().add(stepResult);

        } catch (Exception e) {
            DslExecutionResult.StepResult stepResult = new DslExecutionResult.StepResult();
            stepResult.setStepId(step.getId());
            stepResult.setType(stepType);
            stepResult.setStatus("FAILED");
            stepResult.setError(e.getMessage());
            result.getStepResults().add(stepResult);
            throw new ExecutionException("步骤执行失败: " + e.getMessage(), e);
        }
    }

    /**
     * 处理 ui.goto 步骤
     */
    private void handleGoto(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String url = (String) step.getParameters().get("url");
        if (url == null) {
            throw new ValidationException("ui.goto 缺少 url 参数");
        }
        log.info("[{}] 导航到 URL: {}", runId, url);
        context.navigate(url);
    }

    /**
     * 处理 ui.click 步骤
     */
    private void handleClick(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        if (selector == null) {
            throw new ValidationException("ui.click 缺少 selector 参数");
        }
        log.info("[{}] 点击元素: {}", runId, selector);
        context.click(selector);
    }

    /**
     * 处理 ui.fill 步骤
     */
    private void handleFill(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        String text = (String) step.getParameters().get("text");
        if (selector == null || text == null) {
            throw new ValidationException("ui.fill 缺少 selector 或 text 参数");
        }
        log.info("[{}] 填充输入框: {} = {}", runId, selector, text);
        context.fill(selector, text);
    }

    /**
     * 处理 ui.select 步骤
     */
    private void handleSelect(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        String value = (String) step.getParameters().get("value");
        if (selector == null || value == null) {
            throw new ValidationException("ui.select 缺少 selector 或 value 参数");
        }
        log.info("[{}] 选择选项: {} = {}", runId, selector, value);
        // TODO: 实现实际的 select 逻辑
        log.warn("[{}] ui.select 步骤尚未完全实现", runId);
    }

    /**
     * 处理 ui.expect_visible 步骤
     */
    private void handleExpectVisible(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        if (selector == null) {
            throw new ValidationException("ui.expect_visible 缺少 selector 参数");
        }
        log.info("[{}] 检查元素可见: {}", runId, selector);
        if (!context.isVisible(selector)) {
            throw new ExecutionException("元素不可见: " + selector);
        }
    }

    /**
     * 处理 ui.expect_text 步骤
     */
    private void handleExpectText(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String expectedText = (String) step.getParameters().get("text");
        if (expectedText == null) {
            throw new ValidationException("ui.expect_text 缺少 text 参数");
        }
        log.info("[{}] 检查页面包含文本: {}", runId, expectedText);
        // TODO: 实现实际的文本检查逻辑
        log.warn("[{}] ui.expect_text 步骤尚未完全实现", runId);
    }

    /**
     * 处理 ui.expect_enabled 步骤
     */
    private void handleExpectEnabled(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        if (selector == null) {
            throw new ValidationException("ui.expect_enabled 缺少 selector 参数");
        }
        log.info("[{}] 检查元素已启用: {}", runId, selector);
        // TODO: 实现实际的启用状态检查逻辑
        log.warn("[{}] ui.expect_enabled 步骤尚未完全实现", runId);
    }

    /**
     * 处理 ui.wait_for 步骤
     */
    private void handleWaitFor(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        Integer timeout = (Integer) step.getParameters().get("timeout");
        if (selector == null) {
            throw new ValidationException("ui.wait_for 缺少 selector 参数");
        }
        int timeoutMs = timeout != null ? timeout : 5000;
        log.info("[{}] 等待元素出现: {}, 超时: {}ms", runId, selector, timeoutMs);
        context.waitForSelector(selector, timeoutMs);
    }

    /**
     * 处理 ui.wait_for_url 步骤
     * 等待页面 URL 包含指定文本（用于登录跳转等场景）
     */
    private void handleWaitForUrl(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String urlContains = (String) step.getParameters().get("url_contains");
        if (urlContains == null) {
            urlContains = (String) step.getParameters().get("value");
        }
        if (urlContains == null) {
            throw new ValidationException("ui.wait_for_url 缺少 url_contains 或 value 参数");
        }
        Integer timeout = (Integer) step.getParameters().get("timeout_ms");
        int timeoutMs = timeout != null ? timeout : 30000;
        log.info("[{}] 等待 URL 包含: {}, 超时: {}ms", runId, urlContains, timeoutMs);

        // 使用 waitForNavigation 的 glob 模式匹配
        try {
            context.waitForNavigation("**/*" + urlContains + "*", timeoutMs);
        } catch (Exception e) {
            // glob 匹配失败时，检查当前 URL 是否已经包含目标文本（可能已经跳转完成）
            if (context.getCurrentUrl().contains(urlContains)) {
                log.info("[{}] URL 已匹配: pattern='{}', currentUrl='{}'", runId, urlContains, context.getCurrentUrl());
            } else {
                throw new ExecutionException(
                        "等待 URL 超时: 期望包含 '" + urlContains + "', 当前 URL: " + context.getCurrentUrl());
            }
        }
    }

    /**
     * 处理 ui.screenshot 步骤
     */
    private void handleScreenshot(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String name = (String) step.getParameters().get("name");
        String screenshotName = name != null ? name : "screenshot";
        log.info("[{}] 采集截图: {}", runId, screenshotName);
        context.takeScreenshot(screenshotName);
    }

    /**
     * 处理 ui.hover 步骤
     */
    private void handleHover(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String selector = (String) step.getParameters().get("selector");
        if (selector == null) {
            throw new ValidationException("ui.hover 缺少 selector 参数");
        }
        log.info("[{}] 悬停元素: {}", runId, selector);
        // TODO: 实现实际的悬停逻辑
        log.warn("[{}] ui.hover 步骤尚未完全实现", runId);
    }

    /**
     * 处理 ui.press 步骤
     */
    private void handlePress(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String key = (String) step.getParameters().get("key");
        if (key == null) {
            throw new ValidationException("ui.press 缺少 key 参数");
        }
        log.info("[{}] 按键: {}", runId, key);
        // TODO: 实现实际的按键逻辑
        log.warn("[{}] ui.press 步骤尚未完全实现", runId);
    }

    /**
     * 处理 ui.drag 步骤
     */
    private void handleDrag(DslSchema.Step step, PlaywrightContextInfo context, String runId)
            throws ExecutionException {
        String fromSelector = (String) step.getParameters().get("from");
        String toSelector = (String) step.getParameters().get("to");
        if (fromSelector == null || toSelector == null) {
            throw new ValidationException("ui.drag 缺少 from 或 to 参数");
        }
        log.info("[{}] 拖动元素: {} -> {}", runId, fromSelector, toSelector);
        // TODO: 实现实际的拖动逻辑
        log.warn("[{}] ui.drag 步骤尚未完全实现", runId);
    }

    /**
     * 执行前置条件
     */
    private void executePrecondition(DslSchema.Precondition precondition,
                                     PlaywrightContextInfo context,
                                     String runId) throws ExecutionException {
        log.info("[{}] 执行前置条件: {}", runId, precondition.getDescription());
        // 前置条件通常是导航到初始状态
        if (precondition.getParams() != null && precondition.getParams().containsKey("url")) {
            String url = (String) precondition.getParams().get("url");
            context.navigate(url);
        }
    }

    /**
     * 执行后置条件
     */
    private void executePostcondition(DslSchema.Postcondition postcondition,
                                      PlaywrightContextInfo context,
                                      String runId) throws ExecutionException {
        log.info("[{}] 执行后置条件: {}", runId, postcondition.getDescription());
        // 后置条件通常是清理操作（如登出、关闭对话框等）
        if (postcondition.getParams() != null && postcondition.getParams().containsKey("action")) {
            String action = (String) postcondition.getParams().get("action");
            if ("logout".equals(action)) {
                log.info("[{}] 执行登出操作", runId);
                // TODO: 实现实际的登出逻辑
            }
        }
    }
}
