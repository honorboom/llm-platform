package com.llm.testplatform.registry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Locator 链：按优先级存储多种定位策略
 *
 * 优先级（硬编码，LLM 不可覆盖）：
 * 1. data-testid  → 极高稳定性（confidence >= 0.95）
 * 2. role+name    → 高稳定性（confidence >= 0.85）
 * 3. label        → 中高稳定性（confidence >= 0.80）
 * 4. name 属性    → 中稳定性（confidence >= 0.75）
 * 5. placeholder  → 中稳定性（confidence >= 0.70）
 * 6. css 属性选择器 → 中低稳定性（confidence >= 0.65）
 * 7. text content → 低稳定性（confidence >= 0.60）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class LocatorChain {

    @Builder.Default
    private List<LocatorEntry> entries = new ArrayList<>();

    public void add(LocatorEntry entry) {
        entries.add(entry);
        // 按 confidence 降序排列
        entries.sort(Comparator.comparingDouble(LocatorEntry::getConfidence).reversed());
    }

    public boolean isEmpty() {
        return entries == null || entries.isEmpty();
    }

    /** 获取最高优先级的 locator */
    public LocatorEntry getPrimary() {
        return entries.isEmpty() ? null : entries.get(0);
    }

    /** 获取降级 locator 列表（不含 primary） */
    public List<LocatorEntry> getFallbacks() {
        if (entries.size() <= 1) return List.of();
        return entries.subList(1, entries.size());
    }

    /**
     * 单个 Locator 策略条目
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LocatorEntry {
        /**
         * 策略名：data-testid, role+name, label, name, placeholder, css, text, text_exact
         */
        private String strategy;

        /**
         * 选择器值：
         * - data-testid 策略: "input-username"
         * - role+name 策略: "getByRole('textbox', { name: '用户名' })"
         * - label 策略: "用户名"
         * - name 策略: "username"
         * - css 策略: "input[name='username']"
         * - text 策略: "登录"
         */
        private String value;

        /**
         * 置信度 0.0 ~ 1.0，越高越稳定
         */
        @Builder.Default
        private double confidence = 0.5;

        /**
         * 该 locator 对应的 Playwright 原始格式
         * 例如：[data-testid="input-username"]、[name="username"]
         */
        @JsonProperty("playwright_selector")
        private String playwrightSelector;
    }

    // ═══════════════════════════════════════════════
    // 工厂方法：从属性构造 LocatorEntry
    // ═══════════════════════════════════════════════

    public static LocatorEntry dataTestId(String value) {
        return LocatorEntry.builder()
                .strategy("data-testid")
                .value(value)
                .confidence(0.99)
                .playwrightSelector("[data-testid=\"" + value + "\"]")
                .build();
    }

    public static LocatorEntry roleAndName(String role, String name) {
        return LocatorEntry.builder()
                .strategy("role+name")
                .value("getByRole('" + role + "', { name: '" + name + "' })")
                .confidence(0.90)
                .playwrightSelector(null) // 需要通过 Playwright API 调用
                .build();
    }

    public static LocatorEntry label(String labelText) {
        return LocatorEntry.builder()
                .strategy("label")
                .value(labelText)
                .confidence(0.85)
                .playwrightSelector(null) // 通过 getByLabel() 调用
                .build();
    }

    public static LocatorEntry nameAttr(String name) {
        return LocatorEntry.builder()
                .strategy("name")
                .value(name)
                .confidence(0.75)
                .playwrightSelector("[name=\"" + name + "\"]")
                .build();
    }

    public static LocatorEntry placeholder(String placeholderText) {
        return LocatorEntry.builder()
                .strategy("placeholder")
                .value(placeholderText)
                .confidence(0.70)
                .playwrightSelector("[placeholder=\"" + placeholderText + "\"]")
                .build();
    }

    public static LocatorEntry id(String idValue) {
        // 动态 ID（如 Element Plus 的 el-id-xxx）不稳定，降低置信度
        boolean isDynamic = idValue != null && (
                idValue.matches("el-id-\\d+.*") ||
                idValue.matches("rc-\\d+.*") ||
                idValue.matches("\\w+-\\d{4,}.*"));
        return LocatorEntry.builder()
                .strategy("id")
                .value(idValue)
                .confidence(isDynamic ? 0.10 : 0.80)
                .playwrightSelector("[id=\"" + idValue + "\"]")
                .build();
    }

    public static LocatorEntry css(String cssSelector) {
        return LocatorEntry.builder()
                .strategy("css")
                .value(cssSelector)
                .confidence(0.65)
                .playwrightSelector(cssSelector)
                .build();
    }

    public static LocatorEntry textExact(String text) {
        return LocatorEntry.builder()
                .strategy("text_exact")
                .value(text)
                .confidence(0.60)
                .playwrightSelector(null) // 通过 getByText(exact=true) 调用
                .build();
    }

    public static LocatorEntry text(String text) {
        return LocatorEntry.builder()
                .strategy("text")
                .value(text)
                .confidence(0.55)
                .playwrightSelector(null) // 通过 getByText() 调用
                .build();
    }
}
