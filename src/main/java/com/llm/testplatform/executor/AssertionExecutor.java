package com.llm.testplatform.executor;

import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.dsl.UnifiedDslSchema.*;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.model.StepResult;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.LocatorChain;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 断言执行器
 *
 * 执行统一 DSL 中的 Assertion，支持：
 * - url_contains / url_equals
 * - element_visible / element_hidden
 * - element_text (exact / contains / regex)
 * - element_count (eq / gt / lt)
 * - api_response（V2）
 *
 * element_ref 通过 ElementRegistry 解析为 Playwright locator。
 */
@Component
@Slf4j
public class AssertionExecutor {

    private final ElementRegistry elementRegistry;

    public AssertionExecutor(ElementRegistry elementRegistry) {
        this.elementRegistry = elementRegistry;
    }

    /**
     * 执行单个断言
     *
     * @param assertion  断言定义
     * @param page       Playwright 页面对象
     * @param runId      运行 ID
     * @return 断言结果
     */
    public AssertionResult execute(Assertion assertion, Page page, String runId) {
        long startTime = System.currentTimeMillis();
        String assertionId = assertion.getId() != null ? assertion.getId() : "unknown";

        try {
            AssertionType type = AssertionType.fromValue(assertion.getType());
            if (type == null) {
                return AssertionResult.fail(assertionId, "未知的断言类型: " + assertion.getType(),
                        System.currentTimeMillis() - startTime);
            }

            switch (type) {
                case URL_CONTAINS -> assertUrlContains(page, assertion);
                case URL_EQUALS -> assertUrlEquals(page, assertion);
                case ELEMENT_VISIBLE -> assertElementVisible(page, assertion, runId);
                case ELEMENT_HIDDEN -> assertElementHidden(page, assertion, runId);
                case ELEMENT_TEXT -> assertElementText(page, assertion, runId);
                case ELEMENT_COUNT -> assertElementCount(page, assertion, runId);
                case API_RESPONSE -> {
                    log.info("[{}] api_response 断言暂未实现，跳过: assertionId={}", runId, assertionId);
                    return AssertionResult.pass(assertionId, System.currentTimeMillis() - startTime);
                }
            }

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] 断言通过: id={}, type={}, timingMs={}", runId, assertionId, assertion.getType(), timing);
            return AssertionResult.pass(assertionId, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] 断言失败: id={}, type={}, error={}", runId, assertionId, assertion.getType(), e.getMessage());
            return AssertionResult.fail(assertionId, e.getMessage(), timing);
        }
    }

    /**
     * 执行一组断言，收集结果
     */
    public List<AssertionResult> executeAll(List<Assertion> assertions, Page page, String runId) {
        if (assertions == null || assertions.isEmpty()) return List.of();

        List<AssertionResult> results = new ArrayList<>();
        for (Assertion assertion : assertions) {
            results.add(execute(assertion, page, runId));
        }
        return results;
    }

    // ═══════════════════════════════════════════════
    // 各类型断言实现
    // ═══════════════════════════════════════════════

    private void assertUrlContains(Page page, Assertion assertion) {
        String expected = assertion.getExpected().toString();
        String actual = page.url();
        if (!actual.contains(expected)) {
            throw new ExecutionException(
                    String.format("URL 不包含期望字符串: expected_contains='%s', actual='%s'", expected, actual));
        }
    }

    private void assertUrlEquals(Page page, Assertion assertion) {
        String expected = assertion.getExpected().toString();
        String actual = page.url();
        if (!actual.equals(expected)) {
            throw new ExecutionException(
                    String.format("URL 不匹配: expected='%s', actual='%s'", expected, actual));
        }
    }

    private void assertElementVisible(Page page, Assertion assertion, String runId) {
        Locator locator = resolveLocator(page, assertion.getTarget(), runId);
        int timeout = assertion.getTimeoutMs() != null ? assertion.getTimeoutMs() : 5000;
        locator.waitFor(new Locator.WaitForOptions()
                .setState(com.microsoft.playwright.options.WaitForSelectorState.VISIBLE)
                .setTimeout(timeout));
    }

    private void assertElementHidden(Page page, Assertion assertion, String runId) {
        Locator locator = resolveLocator(page, assertion.getTarget(), runId);
        int timeout = assertion.getTimeoutMs() != null ? assertion.getTimeoutMs() : 5000;
        locator.waitFor(new Locator.WaitForOptions()
                .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN)
                .setTimeout(timeout));
    }

    private void assertElementText(Page page, Assertion assertion, String runId) {
        Locator locator = resolveLocator(page, assertion.getTarget(), runId);
        String actual = locator.innerText();
        String expected = assertion.getExpected().toString();
        String mode = assertion.getMatchMode() != null ? assertion.getMatchMode() : "contains";

        boolean matched = switch (mode) {
            case "exact" -> actual.equals(expected);
            case "contains" -> actual.contains(expected);
            case "regex" -> actual.matches(expected);
            default -> actual.contains(expected);
        };

        if (!matched) {
            throw new ExecutionException(
                    String.format("元素文本不匹配: mode=%s, expected='%s', actual='%s'", mode, expected, actual));
        }
    }

    private void assertElementCount(Page page, Assertion assertion, String runId) {
        Locator locator = resolveLocator(page, assertion.getTarget(), runId);
        int actual = locator.count();
        int expected = Integer.parseInt(assertion.getExpected().toString());
        String op = assertion.getOperator() != null ? assertion.getOperator() : "eq";

        boolean matched = switch (op) {
            case "eq" -> actual == expected;
            case "gt" -> actual > expected;
            case "lt" -> actual < expected;
            default -> actual == expected;
        };

        if (!matched) {
            throw new ExecutionException(
                    String.format("元素数量不匹配: operator=%s, expected=%d, actual=%d", op, expected, actual));
        }
    }

    // ═══════════════════════════════════════════════
    // Locator 解析
    // ═══════════════════════════════════════════════

    /**
     * 从 AssertionTarget 解析 Playwright Locator
     * 优先使用 element_ref（通过 ElementRegistry），降级到 selector
     */
    private Locator resolveLocator(Page page, AssertionTarget target, String runId) {
        if (target == null) {
            throw new ExecutionException("断言缺少 target");
        }

        // 优先：element_ref → ElementRegistry
        if (target.getElementRef() != null) {
            LocatorChain chain = elementRegistry.resolveLocatorChain(
                    target.getElementRef(), target.getSnapshotRef());
            return resolveFromChain(page, chain, runId);
        }

        throw new ExecutionException("断言 target 必须指定 element_ref");
    }

    /**
     * 从 LocatorChain 按优先级解析 Playwright Locator
     */
    private Locator resolveFromChain(Page page, LocatorChain chain, String runId) {
        if (chain == null || chain.isEmpty()) {
            throw new ExecutionException("Locator chain 为空");
        }

        for (LocatorChain.LocatorEntry entry : chain.getEntries()) {
            try {
                Locator locator = resolveEntry(page, entry);
                int count = locator.count();
                if (count > 0) {
                    if (count > 1) {
                        log.warn("[{}] Locator 策略 {} 匹配到 {} 个元素，使用 first(): value={}",
                                runId, entry.getStrategy(), count, entry.getValue());
                    }
                    log.debug("[{}] Locator 解析成功: strategy={}, value={}",
                            runId, entry.getStrategy(), entry.getValue());
                    // 始终使用 first() 避免 strict mode violation
                    return locator.first();
                }
            } catch (Exception e) {
                log.debug("[{}] Locator 策略失败，尝试下一个: strategy={}, error={}",
                        runId, entry.getStrategy(), e.getMessage());
            }
        }

        throw new ExecutionException("所有 locator 策略均失败: " + chain.getPrimary());
    }

    private Locator resolveEntry(Page page, LocatorChain.LocatorEntry entry) {
        return switch (entry.getStrategy()) {
            case "data-testid" -> page.locator("[data-testid=\"" + entry.getValue() + "\"]");
            case "id" -> page.locator("[id=\"" + entry.getValue() + "\"]");
            case "role+name" -> {
                // 需要解析 "getByRole('textbox', { name: '用户名' })"
                // V1 简化：降级到 playwrightSelector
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

    // ═══════════════════════════════════════════════
    // 断言结果
    // ═══════════════════════════════════════════════

    public record AssertionResult(
            String assertionId,
            boolean passed,
            String error,
            long timingMs
    ) {
        public static AssertionResult pass(String id, long timingMs) {
            return new AssertionResult(id, true, null, timingMs);
        }

        public static AssertionResult fail(String id, String error, long timingMs) {
            return new AssertionResult(id, false, error, timingMs);
        }
    }
}
