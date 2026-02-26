package com.llm.testplatform.dsl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.TestDsl;
import com.llm.testplatform.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;

/**
 * DSL 验证器
 * 对 DSL 进行静态校验，包括结构、类型、引用等
 */
@Component
@Slf4j
public class DslValidator {

    private static final Pattern URL_PATTERN = Pattern.compile(
        "^(https?://[^\\s]+|/[^\\s]*)$"
    );

    /**
     * 安全约束：匹配独立的危险关键字（非单词子串）
     * 例如匹配 "eval(" 但不匹配 "evaluate"、"evaluation"
     * 匹配 "javascript:" 但不匹配 "JavaScript 代码" 等描述文本
     */
    private static final Pattern DANGEROUS_EVAL_PATTERN = Pattern.compile(
        "\\beval\\s*\\(", Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DANGEROUS_JS_PATTERN = Pattern.compile(
        "javascript\\s*:", Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DANGEROUS_FUNCTION_PATTERN = Pattern.compile(
        "\\bnew\\s+Function\\s*\\(", Pattern.CASE_INSENSITIVE
    );

    private static final int MAX_STEPS = 60;
    private static final int MAX_TIMEOUT_MS = 180000;  // 3 分钟
    private static final int MAX_API_CALLS = 50;
    private static final int MAX_RETRIES = 5;

    private final ObjectMapper objectMapper;

    public DslValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 从 JSON 字符串解析并验证 DSL
     * 支持两种格式：
     * 1. DslSchema.TestCase 格式：{id, name, steps: [{type, parameters}]}
     * 2. TestDsl 格式：{meta: {name}, steps: [{type, params}]}
     *
     * @param dslJson DSL JSON 字符串
     * @return 解析后的 TestDsl 对象
     * @throws ValidationException 解析或验证失败时抛出
     */
    public TestDsl parseDsl(String dslJson) throws ValidationException {
        if (dslJson == null || dslJson.isEmpty()) {
            throw new ValidationException("DSL JSON 不能为空");
        }

        // 预处理：去除 markdown 代码块包装（LLM 输出常带 ```json ... ```）
        String cleanedJson = stripMarkdownCodeBlock(dslJson);

        // 安全约束验证（所有格式通用）
        validateSecurityConstraints(cleanedJson);

        // 策略 1：尝试解析为 DslSchema.TestCase 格式（顶层 steps + parameters）
        try {
            DslSchema.TestCase testCase = objectMapper.readValue(cleanedJson, DslSchema.TestCase.class);
            if (testCase.getSteps() != null && !testCase.getSteps().isEmpty()) {
                validateTestCase(testCase);
                return convertToTestDsl(testCase);
            }
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            log.debug("非 DslSchema.TestCase 格式: {}", e.getMessage());
        }

        // 策略 2：尝试直接解析为 TestDsl 格式（meta + steps with params）
        try {
            TestDsl testDsl = objectMapper.readValue(cleanedJson, TestDsl.class);
            if (testDsl.getSteps() != null && !testDsl.getSteps().isEmpty()) {
                validateTestDsl(testDsl);
                return testDsl;
            }
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            log.debug("非 TestDsl 格式: {}", e.getMessage());
        }

        // 策略 2.5：尝试解析为 UnifiedDsl schema_version 2.0 格式（action + target）
        try {
            TestDsl unified = tryParseUnifiedDsl(cleanedJson);
            if (unified != null) {
                return unified;
            }
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            log.debug("非 UnifiedDsl 格式: {}", e.getMessage());
        }

        // 策略 3：尝试从嵌套结构中提取 steps（如 {testcase: {steps: [...]}} 或 {test_case: {steps: [...]}}）
        try {
            TestDsl extracted = tryExtractFromNested(cleanedJson);
            if (extracted != null) {
                return extracted;
            }
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            log.debug("嵌套提取失败: {}", e.getMessage());
        }

        // 所有策略失败，记录实际 JSON 的顶层 key 帮助排查
        String topKeys = extractTopLevelKeys(cleanedJson);
        throw new ValidationException(
                "DSL 验证失败: 无法解析出 steps。当前 JSON 顶层字段: " + topKeys + "\n" +
                "支持的格式：\n" +
                "  {\"steps\": [{\"type\": \"ui.goto\", \"parameters\": {\"url\": \"...\"}}]}\n" +
                "  {\"meta\": {...}, \"steps\": [{\"type\": \"ui.goto\", \"params\": {\"url\": \"...\"}}]}\n" +
                "  {\"schema_version\": \"2.0\", \"kind\": \"TestCase\", \"testcase\": {\"steps\": [{\"action\": \"navigate\", \"target\": {\"url\": \"...\"}}]}}");
    }

    /**
     * 去除 markdown 代码块包装
     * LLM 输出常带 ```json ... ``` 或 ``` ... ```，用户直接复制粘贴时会包含这些标记
     */
    private String stripMarkdownCodeBlock(String input) {
        String trimmed = input.trim();
        // 匹配 ```json ... ``` 或 ``` ... ```
        if (trimmed.startsWith("```")) {
            // 去掉开头的 ```json 或 ```
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            // 去掉结尾的 ```
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
            return trimmed.trim();
        }
        return trimmed;
    }

    /**
     * 从嵌套结构中尝试提取 steps
     * 支持：{testcase: {steps:[...]}}, {test_case: {steps:[...]}}, {data: {steps:[...]}}
     */
    @SuppressWarnings("unchecked")
    private TestDsl tryExtractFromNested(String json) throws Exception {
        Map<String, Object> root = objectMapper.readValue(json, Map.class);

        // 尝试从常见的包装键中提取内层对象
        String[] wrapperKeys = {"testcase", "test_case", "testCase", "data", "dsl", "test"};
        for (String key : wrapperKeys) {
            Object nested = root.get(key);
            if (nested instanceof Map) {
                String nestedJson = objectMapper.writeValueAsString(nested);

                // 尝试策略 1: DslSchema.TestCase
                try {
                    DslSchema.TestCase testCase = objectMapper.readValue(nestedJson, DslSchema.TestCase.class);
                    if (testCase.getSteps() != null && !testCase.getSteps().isEmpty()) {
                        log.info("从嵌套字段 '{}' 中提取到 DslSchema.TestCase 格式", key);
                        validateTestCase(testCase);
                        return convertToTestDsl(testCase);
                    }
                } catch (ValidationException e) {
                    throw e;
                } catch (Exception ignored) {}

                // 尝试策略 2: TestDsl
                try {
                    TestDsl testDsl = objectMapper.readValue(nestedJson, TestDsl.class);
                    if (testDsl.getSteps() != null && !testDsl.getSteps().isEmpty()) {
                        log.info("从嵌套字段 '{}' 中提取到 TestDsl 格式", key);
                        validateTestDsl(testDsl);
                        return testDsl;
                    }
                } catch (ValidationException e) {
                    throw e;
                } catch (Exception ignored) {}
            }
        }

        return null;
    }

    /**
     * 尝试解析 UnifiedDsl schema_version 2.0 格式
     * 支持以下结构：
     * 1. 完整格式: { "schema_version": "2.0", "kind": "TestCase", "testcase": { "steps": [...] } }
     * 2. 内层格式: { "steps": [{ "action": "navigate", "target": {...} }], "assertions": [...] }
     * 将 action+target 格式转换为内部 type+params 格式
     */
    @SuppressWarnings("unchecked")
    private TestDsl tryParseUnifiedDsl(String json) throws Exception {
        Map<String, Object> root = objectMapper.readValue(json, Map.class);

        // 确定步骤来源：可能在顶层 steps，也可能在 testcase.steps
        List<Map<String, Object>> rawSteps = null;
        List<Map<String, Object>> rawAssertions = null;
        String name = null;
        String description = null;
        List<String> tags = null;

        // 检查是否是完整的 UnifiedDsl（有 schema_version 或 kind）
        Object testcaseObj = root.get("testcase");
        if (testcaseObj instanceof Map) {
            Map<String, Object> testcase = (Map<String, Object>) testcaseObj;
            rawSteps = (List<Map<String, Object>>) testcase.get("steps");
            rawAssertions = (List<Map<String, Object>>) testcase.get("assertions");
            name = (String) testcase.get("name");
            description = (String) testcase.get("description");
        }

        // 也检查 metadata 中的信息
        Object metadataObj = root.get("metadata");
        if (metadataObj instanceof Map) {
            Map<String, Object> metadata = (Map<String, Object>) metadataObj;
            if (name == null) name = (String) metadata.get("name");
            Object tagsObj = metadata.get("tags");
            if (tagsObj instanceof List) tags = (List<String>) tagsObj;
        }

        // 如果没有从 testcase 中取到 steps，尝试顶层（用户可能只复制了内层）
        if (rawSteps == null) {
            rawSteps = (List<Map<String, Object>>) root.get("steps");
            rawAssertions = (List<Map<String, Object>>) root.get("assertions");
            name = name != null ? name : (String) root.get("name");
            description = description != null ? description : (String) root.get("description");
        }

        if (rawSteps == null || rawSteps.isEmpty()) {
            return null;
        }

        // 检查步骤是否使用 action 格式（而非旧的 type 格式）
        boolean hasActionFormat = rawSteps.stream().anyMatch(s -> s.containsKey("action") && !s.containsKey("type"));
        if (!hasActionFormat) {
            return null; // 不是 unified 格式，跳过
        }

        // 转换步骤：action + target → type + params
        List<TestDsl.Step> convertedSteps = new ArrayList<>();
        int stepIdx = 0;
        for (Map<String, Object> rawStep : rawSteps) {
            stepIdx++;
            String action = (String) rawStep.get("action");
            if (action == null) continue;

            String stepType = mapActionToType(action);
            Map<String, Object> params = new LinkedHashMap<>();

            // 提取 target
            Object targetObj = rawStep.get("target");
            if (targetObj instanceof Map) {
                Map<String, Object> target = (Map<String, Object>) targetObj;
                // url → params.url
                if (target.get("url") != null) {
                    params.put("url", target.get("url"));
                }
                // selector → params.selector
                if (target.get("selector") != null) {
                    params.put("selector", target.get("selector"));
                }
                // element_ref → params.selector（如果没有 selector）
                if (target.get("element_ref") != null) {
                    params.put("element_ref", target.get("element_ref"));
                    if (!params.containsKey("selector")) {
                        params.put("selector", target.get("element_ref"));
                    }
                }
            }

            // value → params.value 或 params.text
            if (rawStep.get("value") != null) {
                String value = rawStep.get("value").toString();
                if ("fill".equals(action)) {
                    params.put("text", value);
                    params.put("value", value);
                } else if ("navigate".equals(action) && !params.containsKey("url")) {
                    params.put("url", value);
                } else if ("press".equals(action)) {
                    params.put("key", value);
                } else if ("select".equals(action)) {
                    params.put("value", value);
                } else {
                    params.put("value", value);
                }
            }

            // key → params.key
            if (rawStep.get("key") != null) {
                params.put("key", rawStep.get("key"));
            }

            TestDsl.Step step = TestDsl.Step.builder()
                    .id("s" + stepIdx)
                    .type(stepType)
                    .params(params)
                    .build();
            convertedSteps.add(step);
        }

        if (convertedSteps.isEmpty()) {
            return null;
        }

        // 转换断言为额外的 assert 步骤
        if (rawAssertions != null) {
            int assertIdx = 0;
            for (Map<String, Object> rawAssertion : rawAssertions) {
                assertIdx++;
                String assertType = (String) rawAssertion.get("type");
                if (assertType == null) continue;

                String mappedType = mapAssertionToStepType(assertType);
                Map<String, Object> params = new LinkedHashMap<>();

                // 提取 target
                Object targetObj = rawAssertion.get("target");
                if (targetObj instanceof Map) {
                    Map<String, Object> target = (Map<String, Object>) targetObj;
                    if (target.get("selector") != null) {
                        params.put("selector", target.get("selector"));
                    }
                    if (target.get("element_ref") != null) {
                        params.put("element_ref", target.get("element_ref"));
                        if (!params.containsKey("selector")) {
                            params.put("selector", target.get("element_ref"));
                        }
                    }
                }

                // expected → params.expected / params.text
                if (rawAssertion.get("expected") != null) {
                    params.put("expected", rawAssertion.get("expected"));
                    if (assertType.contains("text")) {
                        params.put("text", rawAssertion.get("expected").toString());
                    }
                    if (assertType.contains("url")) {
                        params.put("url", rawAssertion.get("expected").toString());
                    }
                }

                TestDsl.Step assertStep = TestDsl.Step.builder()
                        .id("a" + assertIdx)
                        .type(mappedType)
                        .params(params)
                        .build();
                convertedSteps.add(assertStep);
            }
        }

        // 构建 TestDsl
        TestDsl dsl = new TestDsl();
        dsl.setMeta(TestDsl.Meta.builder()
                .name(name)
                .description(description)
                .tags(tags)
                .version(1)
                .build());
        dsl.setBudgets(TestDsl.Budget.builder().build());
        dsl.setSteps(convertedSteps);

        log.info("成功解析 UnifiedDsl 格式: steps={}, assertions={}", rawSteps.size(),
                rawAssertions != null ? rawAssertions.size() : 0);
        validateTestDsl(dsl);
        return dsl;
    }

    /**
     * 将 UnifiedDsl action 映射为内部 step type
     */
    private String mapActionToType(String action) {
        return switch (action) {
            case "navigate" -> "ui.goto";
            case "fill" -> "ui.fill";
            case "click" -> "ui.click";
            case "select" -> "ui.select";
            case "hover" -> "ui.hover";
            case "press" -> "ui.press";
            case "wait" -> "ui.wait_for";
            case "wait_for_url" -> "ui.wait_for_url";
            case "screenshot" -> "ui.screenshot";
            case "upload" -> "ui.upload";
            case "assert" -> "ui.expect_visible";
            default -> "ui." + action;
        };
    }

    /**
     * 将 UnifiedDsl assertion type 映射为内部 step type
     */
    private String mapAssertionToStepType(String assertionType) {
        return switch (assertionType) {
            case "element_visible" -> "ui.expect_visible";
            case "element_hidden" -> "ui.expect_visible";
            case "element_text" -> "ui.expect_text";
            case "element_count" -> "ui.expect_visible";
            case "url_contains" -> "ui.expect_text";
            case "url_equals" -> "ui.expect_text";
            default -> "ui.expect_visible";
        };
    }

    /**
     * 提取 JSON 的顶层 key（用于错误提示）
     */
    @SuppressWarnings("unchecked")
    private String extractTopLevelKeys(String json) {
        try {
            Map<String, Object> map = objectMapper.readValue(json, Map.class);
            return String.join(", ", map.keySet());
        } catch (Exception e) {
            return "(JSON 解析失败)";
        }
    }

    /**
     * 验证 TestDsl 格式的 DSL（meta + steps with params）
     */
    private void validateTestDsl(TestDsl testDsl) throws ValidationException {
        if (testDsl.getSteps() == null || testDsl.getSteps().isEmpty()) {
            throw new ValidationException("steps 不能为空");
        }
        if (testDsl.getSteps().size() > MAX_STEPS) {
            throw new ValidationException("步骤数不能超过 " + MAX_STEPS + "，当前: " + testDsl.getSteps().size());
        }

        Set<String> stepIds = new HashSet<>();
        for (int i = 0; i < testDsl.getSteps().size(); i++) {
            TestDsl.Step step = testDsl.getSteps().get(i);
            if (step.getType() == null || step.getType().trim().isEmpty()) {
                throw new ValidationException("步骤 " + i + " 的 type 不能为空");
            }
            // 检查步骤类型白名单
            DslSchema.StepType stepType = DslSchema.StepType.fromValue(step.getType());
            if (stepType == null) {
                throw new ValidationException("步骤 " + i + " 的 type 无效: " + step.getType());
            }
            // 验证 step ID 唯一性
            if (step.getId() != null && !stepIds.add(step.getId())) {
                throw new ValidationException("步骤 ID 重复: " + step.getId());
            }
        }

        log.info("✅ TestDsl 格式验证通过");
    }

    /**
     * 将 DslSchema.TestCase 转换为 TestDsl
     */
    private TestDsl convertToTestDsl(DslSchema.TestCase testCase) {
        TestDsl dsl = new TestDsl();

        // 转换元数据
        TestDsl.Meta meta = TestDsl.Meta.builder()
                .name(testCase.getName())
                .description(testCase.getDescription())
                .tags(testCase.getTags())
                .version(1)
                .build();
        dsl.setMeta(meta);

        // 转换数据
        if (testCase.getData() != null && testCase.getData().getValues() != null) {
            dsl.setData(testCase.getData().getValues());
        }

        // 转换预算配置
        TestDsl.Budget budget = TestDsl.Budget.builder()
                .maxSteps(60)
                .maxSeconds(180)
                .maxApiCalls(50)
                .build();

        if (testCase.getConfig() != null) {
            if (testCase.getConfig().getTotalTimeoutMs() != null) {
                budget.setMaxSeconds(testCase.getConfig().getTotalTimeoutMs() / 1000);
            }
        }
        dsl.setBudgets(budget);

        // 转换步骤
        if (testCase.getSteps() != null) {
            List<TestDsl.Step> convertedSteps = new ArrayList<>();
            for (DslSchema.Step schemaStep : testCase.getSteps()) {
                TestDsl.Step step = TestDsl.Step.builder()
                        .id(schemaStep.getId())
                        .type(schemaStep.getType())
                        .params(schemaStep.getParameters())
                        .build();
                convertedSteps.add(step);
            }
            dsl.setSteps(convertedSteps);
        }

        return dsl;
    }

    /**
     * 验证 DSL JSON 字符串（仅验证，不返回值）
     * @param dslJson DSL JSON 字符串
     * @throws ValidationException 验证失败时抛出
     */
    public void validateDslJson(String dslJson) throws ValidationException {
        parseDsl(dslJson);
    }

    /**
     * 验证 DSL 的安全性
     * @param dsl 已解析的 TestDsl 对象
     * @param baseUrl 项目基础 URL
     * @param allowedDomains 允许的域名列表
     * @throws ValidationException 安全验证失败时抛出
     */
    public void validateDslSecurity(TestDsl dsl, String baseUrl, List<String> allowedDomains) throws ValidationException {
        if (dsl == null || dsl.getSteps() == null) {
            return;
        }

        for (int i = 0; i < dsl.getSteps().size(); i++) {
            TestDsl.Step step = dsl.getSteps().get(i);

            if (step.getParams() == null) {
                continue;
            }

            // 检查 URL 参数的安全性（针对 UI 导航步骤）
            if ("ui.goto".equals(step.getType())) {
                Object urlParam = step.getParams().get("url");
                if (urlParam != null) {
                    String url = urlParam.toString();

                    // 验证 URL 是否在允许的域名范围内
                    if (!isUrlAllowed(url, baseUrl, allowedDomains)) {
                        throw new ValidationException(
                                "步骤 " + i + " (ui.goto) 的 URL 不在允许的范围内: " + url +
                                        ", 允许的基础 URL: " + baseUrl + ", 允许的域名: " + allowedDomains
                        );
                    }
                }
            }

            // 检查 API 调用的 URL
            if ("api.request".equals(step.getType())) {
                Object urlParam = step.getParams().get("url");
                if (urlParam != null) {
                    String url = urlParam.toString();

                    if (!isUrlAllowed(url, baseUrl, allowedDomains)) {
                        throw new ValidationException(
                                "步骤 " + i + " (api.request) 的 URL 不在允许的范围内: " + url +
                                        ", 允许的基础 URL: " + baseUrl + ", 允许的域名: " + allowedDomains
                        );
                    }
                }
            }
        }

        log.info("DSL 安全验证通过");
    }

    /**
     * 检查 URL 是否在允许的范围内
     */
    private boolean isUrlAllowed(String url, String baseUrl, List<String> allowedDomains) {
        if (url == null || url.isEmpty()) {
            return false;
        }

        // 相对路径总是允许的
        if (url.startsWith("/")) {
            return true;
        }

        // 绝对路径：检查是否与基础 URL 匹配
        if (baseUrl != null && !baseUrl.isEmpty()) {
            if (url.startsWith(baseUrl)) {
                return true;
            }

            // 尝试提取基础 URL 的域名
            try {
                java.net.URI baseUri = java.net.URI.create(baseUrl);
                String baseDomain = baseUri.getHost();

                java.net.URI testUri = java.net.URI.create(url);
                String testDomain = testUri.getHost();

                if (baseDomain != null && baseDomain.equals(testDomain)) {
                    return true;
                }
            } catch (Exception e) {
                log.warn("URL 解析失败: {}", url);
            }
        }

        // 检查允许的域名列表
        if (allowedDomains != null && !allowedDomains.isEmpty()) {
            try {
                java.net.URI testUri = java.net.URI.create(url);
                String testDomain = testUri.getHost();

                if (testDomain != null) {
                    for (String allowedDomain : allowedDomains) {
                        if (testDomain.equals(allowedDomain) || testDomain.endsWith("." + allowedDomain)) {
                            return true;
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("URL 解析失败: {}", url);
            }
        }

        return false;
    }

    /**
     * 静态验证方法 - 用于 DslCompiler 的快速验证
     */
    public static void validate(DslSchema.TestCase testCase) throws ValidationException {
        if (testCase == null) {
            throw new ValidationException("TestCase 不能为空");
        }
        // 执行基本验证
        validateBasicFieldsStatic(testCase);
    }

    /**
     * 验证基本字段（静态版本）
     * name/id 为可选，只验证 steps 是否存在
     */
    private static void validateBasicFieldsStatic(DslSchema.TestCase testCase) throws ValidationException {
        if (testCase.getSteps() == null || testCase.getSteps().isEmpty()) {
            throw new ValidationException("TestCase 必须至少包含一个步骤");
        }
        if (testCase.getSteps().size() > MAX_STEPS) {
            throw new ValidationException("步骤数不能超过 " + MAX_STEPS);
        }
    }

    /**
     * 验证完整的 TestCase DSL
     */
    public void validateTestCase(DslSchema.TestCase testCase) throws ValidationException {
        log.info("开始验证 DSL: name={}", testCase.getName());

        try {
            // 基本字段验证
            validateBasicFields(testCase);

            // 步骤验证
            validateSteps(testCase.getSteps());

            // 断言验证
            validateAssertions(testCase.getSteps());

            // 全局配置验证
            if (testCase.getConfig() != null) {
                validateConfig(testCase.getConfig());
            }

            // 前置后置条件验证
            validateConditions(testCase.getPreconditions(), testCase.getPostconditions());

            log.info("✅ DSL 验证通过");

        } catch (ValidationException e) {
            log.error("❌ DSL 验证失败: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * 验证基本字段
     * name/id/dsl_version 为可选：LLM 生成的 DSL 可能不含这些字段，由外层表单或 Service 补充
     */
    private void validateBasicFields(DslSchema.TestCase testCase) throws ValidationException {
        // name 和 id 不再强制要求 — 这些是表单级字段，Service 层会补充
        if (testCase.getName() == null || testCase.getName().trim().isEmpty()) {
            log.debug("DSL JSON 缺少 name 字段，将由 Service 层补充");
        }

        if (testCase.getId() == null || testCase.getId().trim().isEmpty()) {
            log.debug("DSL JSON 缺少 id 字段，将由 Service 层补充");
        }

        // dsl_version 不再强制要求 — DslSchema.TestCase 有默认值 "1.0"

        // 环境配置验证
        if (testCase.getEnvironments() != null && testCase.getEnvironments().getEnvironments() != null) {
            if (testCase.getEnvironments().getEnvironments().isEmpty()) {
                throw new ValidationException("environments 不能为空");
            }
        }
    }

    /**
     * 验证步骤
     */
    private void validateSteps(List<DslSchema.Step> steps) throws ValidationException {
        if (steps == null || steps.isEmpty()) {
            throw new ValidationException("steps 不能为空");
        }

        if (steps.size() > MAX_STEPS) {
            throw new ValidationException("步骤数不能超过 " + MAX_STEPS + "，当前: " + steps.size());
        }

        Set<String> stepIds = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            DslSchema.Step step = steps.get(i);
            validateStep(step, i, stepIds);
        }
    }

    /**
     * 验证单个步骤
     */
    private void validateStep(DslSchema.Step step, int index, Set<String> stepIds) throws ValidationException {
        if (step.getType() == null || step.getType().trim().isEmpty()) {
            throw new ValidationException("步骤 " + index + " 的 type 不能为空");
        }

        // 检查步骤类型是否有效
        DslSchema.StepType stepType = DslSchema.StepType.fromValue(step.getType());
        if (stepType == null) {
            throw new ValidationException("步骤 " + index + " 的 type 无效: " + step.getType());
        }

        // 验证步骤 ID 唯一性
        if (step.getId() != null && !stepIds.add(step.getId())) {
            throw new ValidationException("步骤 ID 重复: " + step.getId());
        }

        // 验证 URL（针对 goto 步骤）
        if ("ui.goto".equals(step.getType())) {
            String url = (String) step.getParameters().get("url");
            if (url == null || url.trim().isEmpty()) {
                throw new ValidationException("步骤 " + index + " (ui.goto) 的 url 参数不能为空");
            }
            if (!URL_PATTERN.matcher(url).matches()) {
                throw new ValidationException("步骤 " + index + " (ui.goto) 的 url 格式无效: " + url);
            }
        }

        // 验证选择器（针对 UI 步骤）
        if (step.getType().startsWith("ui.")) {
            String selector = (String) step.getParameters().get("selector");
            if (selector != null && !isValidSelector(selector)) {
                throw new ValidationException("步骤 " + index + " 的 selector 格式无效: " + selector);
            }
        }

        // 验证超时
        if (step.getTimeout() != null && step.getTimeout().getTimeoutMs() != null) {
            int timeout = step.getTimeout().getTimeoutMs();
            if (timeout <= 0 || timeout > MAX_TIMEOUT_MS) {
                throw new ValidationException("步骤 " + index + " 的 timeout 必须在 1-" + MAX_TIMEOUT_MS + " 之间");
            }
        }

        // 验证重试
        if (step.getRetry() != null && step.getRetry().getMaxRetries() != null) {
            int retries = step.getRetry().getMaxRetries();
            if (retries < 0 || retries > MAX_RETRIES) {
                throw new ValidationException("步骤 " + index + " 的 maxRetries 不能超过 " + MAX_RETRIES);
            }
        }
    }

    /**
     * 验证选择器格式
     * 支持格式: data-testid=xxx, css=xxx, text_exact=xxx, text=xxx, id=xxx, name=xxx, placeholder=xxx, xpath=xxx
     * 以及原生 CSS 选择器: #xxx, .xxx, [xxx], tag, tag.class, tag#id 等
     */
    private boolean isValidSelector(String selector) {
        if (selector == null || selector.trim().isEmpty()) {
            return false;
        }

        String trimmed = selector.trim();

        // 带前缀的选择器格式
        if (trimmed.startsWith("data-testid=") ||
               trimmed.startsWith("css=") ||
               trimmed.startsWith("text_exact=") ||
               trimmed.startsWith("text=") ||
               trimmed.startsWith("id=") ||
               trimmed.startsWith("name=") ||
               trimmed.startsWith("placeholder=") ||
               trimmed.startsWith("xpath=")) {
            return true;
        }

        // 原生 CSS 选择器：以 #, ., [ 开头或以字母开头（标签名如 button, div, input）
        if (trimmed.startsWith("[") || trimmed.startsWith("#") || trimmed.startsWith(".")) {
            return true;
        }

        // 以字母开头的选择器（标签名选择器，如 button.el-button, div > span, input[type=text]）
        if (Character.isLetter(trimmed.charAt(0))) {
            return true;
        }

        return false;
    }

    /**
     * 验证断言
     */
    private void validateAssertions(List<DslSchema.Step> steps) throws ValidationException {
        for (int i = 0; i < steps.size(); i++) {
            DslSchema.Step step = steps.get(i);
            if (step.getAssertions() != null) {
                for (int j = 0; j < step.getAssertions().size(); j++) {
                    DslSchema.Assertion assertion = step.getAssertions().get(j);
                    validateAssertion(assertion, i, j);
                }
            }
        }
    }

    /**
     * 验证单个断言
     */
    private void validateAssertion(DslSchema.Assertion assertion, int stepIndex, int assertionIndex)
            throws ValidationException {
        if (assertion.getType() == null || assertion.getType().trim().isEmpty()) {
            throw new ValidationException("步骤 " + stepIndex + " 的断言 " + assertionIndex + " 的 type 不能为空");
        }

        // 检查断言类型是否有效
        DslSchema.AssertionType assertionType = DslSchema.AssertionType.fromValue(assertion.getType());
        if (assertionType == null) {
            throw new ValidationException("步骤 " + stepIndex + " 的断言 " + assertionIndex + " 的 type 无效: " +
                    assertion.getType());
        }

        // 断言不能包含模糊描述
        if (assertion.getDescription() != null) {
            String desc = assertion.getDescription().toLowerCase();
            if (desc.contains("maybe") || desc.contains("possibly") || desc.contains("might")) {
                throw new ValidationException("步骤 " + stepIndex + " 的断言 " + assertionIndex +
                        " 不能包含模糊描述（maybe, possibly, might）");
            }
        }
    }

    /**
     * 验证全局配置
     */
    private void validateConfig(DslSchema.Config config) throws ValidationException {
        if (config.getTotalTimeoutMs() != null && config.getTotalTimeoutMs() > MAX_TIMEOUT_MS) {
            throw new ValidationException("总超时时间不能超过 " + MAX_TIMEOUT_MS + " ms");
        }

        if (config.getRetryStrategy() != null && config.getRetryStrategy().getMaxRetries() != null) {
            if (config.getRetryStrategy().getMaxRetries() > MAX_RETRIES) {
                throw new ValidationException("重试次数不能超过 " + MAX_RETRIES);
            }
        }
    }

    /**
     * 验证前置后置条件
     */
    private void validateConditions(List<DslSchema.Precondition> preconditions,
                                     List<DslSchema.Postcondition> postconditions)
            throws ValidationException {
        // 验证前置条件类型
        if (preconditions != null) {
            for (DslSchema.Precondition pre : preconditions) {
                if (pre.getType() == null || pre.getType().trim().isEmpty()) {
                    throw new ValidationException("precondition 的 type 不能为空");
                }
            }
        }

        // 验证后置条件类型
        if (postconditions != null) {
            for (DslSchema.Postcondition post : postconditions) {
                if (post.getType() == null || post.getType().trim().isEmpty()) {
                    throw new ValidationException("postcondition 的 type 不能为空");
                }
            }
        }
    }

    /**
     * 验证 DSL 中不包含禁止的内容
     *
     * 安全检查策略：
     * - 检测实际的代码执行模式（eval()、javascript:、new Function()），而不是简单子串匹配
     * - 避免误判：LLM 生成的描述文本中可能包含 "evaluate"、"JavaScript 测试" 等正常词汇
     */
    public void validateSecurityConstraints(String dslJson) throws ValidationException {
        // 检查是否包含实际的代码执行模式
        if (DANGEROUS_EVAL_PATTERN.matcher(dslJson).find()) {
            throw new ValidationException("DSL 禁止包含 eval() 代码执行");
        }

        if (DANGEROUS_JS_PATTERN.matcher(dslJson).find()) {
            throw new ValidationException("DSL 禁止包含 javascript: 协议");
        }

        if (DANGEROUS_FUNCTION_PATTERN.matcher(dslJson).find()) {
            throw new ValidationException("DSL 禁止包含 new Function() 动态代码");
        }

        // 检查模板变量占位符闭合
        if (dslJson.contains("{{") && !dslJson.contains("}}")) {
            throw new ValidationException("DSL 中的变量占位符 {{}} 未正确闭合");
        }
    }
}
