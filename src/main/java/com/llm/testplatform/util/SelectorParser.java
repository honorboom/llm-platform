package com.llm.testplatform.util;

import com.llm.testplatform.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Selector 解析器（将 DSL 格式转换为 Playwright 格式）
 */
@Component
@Slf4j
public class SelectorParser {

    /**
     * 解析 selector 为 Playwright 格式
     * 支持格式：
     * - data-testid=xxx  => [data-testid="xxx"]
     * - css=...          => 原样（CSS 选择器）
     * - text_exact=...   => getByText(..., exact=true)（精确匹配，推荐）
     * - text=...         => getByText(...)（子串匹配，可能匹配多个元素）
     * - role=button[name=xxx] => getByRole(BUTTON, {name: "xxx"})（角色选择器，推荐）
     * - id=xxx           => [id="xxx"]
     * - name=xxx         => [name="xxx"]
     * - placeholder=xxx  => [placeholder="xxx"]
     * - #xxx             => #xxx（CSS ID 选择器）
     * - .xxx             => .xxx（CSS 类选择器）
     * - [xxx]            => [xxx]（CSS 属性选择器）
     * - xpath=...        => xpath=...（XPath 选择器）
     */
    public String parseSelector(String selector) throws ValidationException {
        if (selector == null || selector.trim().isEmpty()) {
            throw new ValidationException("Selector 不能为空");
        }

        String trimmed = selector.trim();

        if (trimmed.startsWith("data-testid=")) {
            String testId = trimmed.substring("data-testid=".length());
            return "[data-testid=\"" + testId + "\"]";
        } else if (trimmed.startsWith("css=")) {
            return trimmed.substring("css=".length());
        } else if (trimmed.startsWith("role=")) {
            // 角色选择器: role=button[name=提交] => role:button:提交
            return parseRoleSelector(trimmed);
        } else if (trimmed.startsWith("text_exact=")) {
            String text = trimmed.substring("text_exact=".length());
            return "text_exact:" + text;
        } else if (trimmed.startsWith("text=")) {
            String text = trimmed.substring("text=".length());
            return "text:" + text;
        } else if (trimmed.startsWith("id=")) {
            String id = trimmed.substring("id=".length());
            return "[id=\"" + id + "\"]";
        } else if (trimmed.startsWith("name=")) {
            String name = trimmed.substring("name=".length());
            return "[name=\"" + name + "\"]";
        } else if (trimmed.startsWith("placeholder=")) {
            String placeholder = trimmed.substring("placeholder=".length());
            return "[placeholder=\"" + placeholder + "\"]";
        } else if (trimmed.startsWith("xpath=")) {
            // Playwright 支持 xpath= 前缀
            return trimmed;
        } else if (trimmed.startsWith("#") || trimmed.startsWith(".")) {
            // CSS ID 或 class 选择器，直接使用
            return trimmed;
        } else if (trimmed.startsWith("[")) {
            // CSS 属性选择器，确保属性值已加引号
            return sanitizeAttributeSelector(trimmed);
        } else {
            log.warn("未识别的 selector 格式，尝试作为 CSS 选择器使用: {}", trimmed);
            return trimmed;
        }
    }

    /**
     * 判断是否为 text selector（包括精确匹配和模糊匹配）
     */
    public boolean isTextSelector(String parsedSelector) {
        return parsedSelector.startsWith("text:") || parsedSelector.startsWith("text_exact:");
    }

    /**
     * 判断是否为角色选择器（role:button:提交 格式）
     */
    public boolean isRoleSelector(String parsedSelector) {
        return parsedSelector.startsWith("role:");
    }

    /**
     * 判断是否为精确文本匹配 selector
     */
    public boolean isExactTextSelector(String parsedSelector) {
        return parsedSelector.startsWith("text_exact:");
    }

    /**
     * 从 text selector 提取文本内容（兼容 text: 和 text_exact: 两种格式）
     */
    public String extractTextFromSelector(String parsedSelector) {
        if (parsedSelector.startsWith("text_exact:")) {
            return parsedSelector.substring("text_exact:".length());
        }
        if (parsedSelector.startsWith("text:")) {
            return parsedSelector.substring("text:".length());
        }
        return null;
    }

    /**
     * 从 role selector 提取角色名（如 role:button:提交 → button）
     */
    public String extractRoleFromSelector(String parsedSelector) {
        if (!parsedSelector.startsWith("role:")) return null;
        String[] parts = parsedSelector.substring("role:".length()).split(":", 2);
        return parts[0];
    }

    /**
     * 从 role selector 提取 name（如 role:button:提交 → 提交，无 name 时返回 null）
     */
    public String extractRoleNameFromSelector(String parsedSelector) {
        if (!parsedSelector.startsWith("role:")) return null;
        String[] parts = parsedSelector.substring("role:".length()).split(":", 2);
        return parts.length > 1 && !parts[1].isEmpty() ? parts[1] : null;
    }

    /**
     * 解析 role= 选择器格式
     * 支持格式：
     * - role=button[name=提交]   => role:button:提交
     * - role=link[name=详情]     => role:link:详情
     * - role=textbox[name=用户名] => role:textbox:用户名
     * - role=button              => role:button:
     */
    private String parseRoleSelector(String selector) {
        // 去掉 "role=" 前缀
        String roleStr = selector.substring("role=".length());

        // 解析 role[name=xxx] 格式
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\w+)(?:\\[name=([^\\]]+)\\])?$")
                .matcher(roleStr);

        if (m.matches()) {
            String role = m.group(1);
            String name = m.group(2);
            return "role:" + role + ":" + (name != null ? name : "");
        }

        // 无法解析时直接作为角色名
        log.warn("role 选择器格式不标准，尝试直接使用: {}", selector);
        return "role:" + roleStr + ":";
    }

    /**
     * 修正 CSS 属性选择器中未加引号的属性值
     * 例：[placeholder=请输入 Mock 名称] → [placeholder="请输入 Mock 名称"]
     * 支持操作符：=, *=, ^=, $=, ~=, |=
     */
    private String sanitizeAttributeSelector(String selector) {
        return selector.replaceAll(
                "\\[([\\w-]+)([~|^$*]?=)(?![\"'])([^\\]]+)\\]",
                "[$1$2\"$3\"]"
        );
    }
}
