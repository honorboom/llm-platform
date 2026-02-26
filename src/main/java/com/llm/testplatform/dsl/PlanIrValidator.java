package com.llm.testplatform.dsl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.util.*;

/**
 * Plan IR 校验器
 *
 * 校验层次：
 * 1. JSON Schema 校验（结构、类型、枚举、additionalProperties）
 * 2. 业务校验（element_ref 存在性、action 参数完整性、安全约束等）
 *
 * 错误码规范：
 * - E_SCHEMA_INVALID: JSON Schema 校验失败
 * - E_REF_UNRESOLVED: element_ref 在 snapshot 中不存在
 * - E_REF_NOT_INTERACTIVE: 引用的元素不可交互
 * - E_ACTION_PARAMS_MISMATCH: action 对应参数缺失
 * - E_NAVIGATE_URL_BLOCKED: URL 不在白名单
 * - E_SECURITY_VIOLATION: 包含危险代码模式
 * - E_FALLBACK_NO_REASON: fallback_selector 缺少 reason
 * - E_POLICY_VIOLATION: 违反业务策略
 */
@Component
@Slf4j
public class PlanIrValidator {

    private static final Set<String> ACTIONS_REQUIRING_ELEMENT_REF = Set.of(
            "fill", "click", "select", "hover"
    );

    private static final Set<String> ACTIONS_REQUIRING_VALUE = Set.of(
            "navigate", "fill", "select", "press"
    );

    private static final Set<String> ASSERTION_TYPES_REQUIRING_ELEMENT_REF = Set.of(
            "element_visible", "element_hidden", "element_text", "element_count"
    );

    private final ObjectMapper objectMapper;
    private JsonSchema planIrSchema;
    private JsonSchema hardenPlanIrSchema;

    public PlanIrValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        planIrSchema = loadSchema("/plan-ir-schema.json", "Plan IR");
        hardenPlanIrSchema = loadSchema("/schemas/harden_plan_ir_schema.json", "Harden Plan IR");
    }

    private JsonSchema loadSchema(String resourcePath, String name) {
        try {
            InputStream schemaStream = getClass().getResourceAsStream(resourcePath);
            if (schemaStream != null) {
                JsonNode schemaNode = objectMapper.readTree(schemaStream);
                JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
                JsonSchema schema = factory.getSchema(schemaNode);
                log.info("{} JSON Schema 加载成功", name);
                return schema;
            } else {
                log.warn("{} 未找到，跳过 Schema 校验", name);
            }
        } catch (Exception e) {
            log.error("{} JSON Schema 加载失败", name, e);
        }
        return null;
    }

    /**
     * 完整校验 Plan IR（标准 Schema）
     */
    public ValidationResult validate(String planJson,
                                      Set<String> availableElementIds,
                                      Set<String> interactiveElementIds,
                                      List<String> allowedDomains) {
        return doValidate(planIrSchema, planJson, availableElementIds, interactiveElementIds, allowedDomains);
    }

    /**
     * 完整校验 Plan IR（加固专用 Schema，支持 recording_ref、boundary_test_variants 等字段）
     */
    public ValidationResult validateHarden(String planJson,
                                            Set<String> availableElementIds,
                                            Set<String> interactiveElementIds,
                                            List<String> allowedDomains) {
        return doValidate(hardenPlanIrSchema, planJson, availableElementIds, interactiveElementIds, allowedDomains);
    }

    private ValidationResult doValidate(JsonSchema schema,
                                         String planJson,
                                         Set<String> availableElementIds,
                                         Set<String> interactiveElementIds,
                                         List<String> allowedDomains) {
        List<ValidationError> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        // 1. JSON Schema 校验
        if (schema != null) {
            try {
                JsonNode planNode = objectMapper.readTree(planJson);
                Set<com.networknt.schema.ValidationMessage> schemaErrors = schema.validate(planNode);
                for (com.networknt.schema.ValidationMessage msg : schemaErrors) {
                    errors.add(new ValidationError(
                            "E_SCHEMA_INVALID",
                            msg.getPath(),
                            msg.getMessage(),
                            "error",
                            null
                    ));
                }
            } catch (Exception e) {
                errors.add(new ValidationError(
                        "E_SCHEMA_INVALID", "$", "JSON 解析失败: " + e.getMessage(), "error", null
                ));
                return new ValidationResult(errors, warnings);
            }
        }

        // 如果 Schema 校验已有严重错误，提前返回
        if (!errors.isEmpty()) {
            return new ValidationResult(errors, warnings);
        }

        // 2. 反序列化为 PlanIR.Plan
        PlanIR.Plan plan;
        try {
            plan = objectMapper.readValue(planJson, PlanIR.Plan.class);
        } catch (Exception e) {
            errors.add(new ValidationError(
                    "E_SCHEMA_INVALID", "$", "反序列化失败: " + e.getMessage(), "error", null
            ));
            return new ValidationResult(errors, warnings);
        }

        // 3. 业务校验
        validateSteps(plan, availableElementIds, interactiveElementIds, allowedDomains, errors, warnings);
        validateAssertions(plan, availableElementIds, errors, warnings);
        validateSecurity(planJson, errors);

        return new ValidationResult(errors, warnings);
    }

    private void validateSteps(PlanIR.Plan plan,
                                Set<String> availableElementIds,
                                Set<String> interactiveElementIds,
                                List<String> allowedDomains,
                                List<ValidationError> errors,
                                List<String> warnings) {
        if (plan.getSteps() == null) return;

        Set<String> usedElementRefs = new HashSet<>();

        for (int i = 0; i < plan.getSteps().size(); i++) {
            PlanIR.Step step = plan.getSteps().get(i);
            String path = "$.steps[" + i + "]";

            // B3: action 对应参数完整性
            if (ACTIONS_REQUIRING_ELEMENT_REF.contains(step.getAction())) {
                if (step.getElementRef() == null && step.getFallbackSelector() == null) {
                    errors.add(new ValidationError(
                            "E_ACTION_PARAMS_MISMATCH", path + ".element_ref",
                            "action='" + step.getAction() + "' 要求 element_ref 或 fallback_selector",
                            "error",
                            "请为此操作指定目标元素的 element_ref"
                    ));
                }
            }

            if (ACTIONS_REQUIRING_VALUE.contains(step.getAction())) {
                if (step.getValue() == null || step.getValue().isEmpty()) {
                    errors.add(new ValidationError(
                            "E_ACTION_PARAMS_MISMATCH", path + ".value",
                            "action='" + step.getAction() + "' 要求 value 字段",
                            "error",
                            "请为此操作提供 value"
                    ));
                }
            }

            // B1: element_ref 存在性
            if (step.getElementRef() != null && availableElementIds != null) {
                if (!availableElementIds.contains(step.getElementRef())) {
                    String available = String.join(", ", availableElementIds);
                    errors.add(new ValidationError(
                            "E_REF_UNRESOLVED", path + ".element_ref",
                            "element_ref '" + step.getElementRef() + "' 在 snapshot 中不存在。可用: " + available,
                            "error",
                            "请从可用元素中选择正确的 element_ref"
                    ));
                }
            }

            // B2: 可交互性检查
            if (step.getElementRef() != null && interactiveElementIds != null
                    && ACTIONS_REQUIRING_ELEMENT_REF.contains(step.getAction())) {
                if (!interactiveElementIds.contains(step.getElementRef())) {
                    errors.add(new ValidationError(
                            "E_REF_NOT_INTERACTIVE", path + ".element_ref",
                            "element_ref '" + step.getElementRef() + "' 对应的元素不可交互",
                            "error",
                            "请选择一个可交互的元素"
                    ));
                }
            }

            // B4: navigate URL 域名校验
            if ("navigate".equals(step.getAction()) && step.getValue() != null && allowedDomains != null) {
                String url = step.getValue();
                if (!url.startsWith("/") && !isUrlAllowed(url, allowedDomains)) {
                    errors.add(new ValidationError(
                            "E_NAVIGATE_URL_BLOCKED", path + ".value",
                            "URL '" + url + "' 不在允许的域名范围内",
                            "error",
                            "请使用相对路径或允许的域名"
                    ));
                }
            }

            // B8: fallback_selector 必须有 reason
            if (step.getFallbackSelector() != null) {
                if (step.getFallbackSelector().getReason() == null
                        || step.getFallbackSelector().getReason().length() < 10) {
                    errors.add(new ValidationError(
                            "E_FALLBACK_NO_REASON", path + ".fallback_selector.reason",
                            "fallback_selector 的 reason 必须至少 10 个字符",
                            "error",
                            "请说明为何无法使用 element_ref"
                    ));
                }
            }

            // B9: 同一 element_ref 重复 fill（warning）
            if ("fill".equals(step.getAction()) && step.getElementRef() != null) {
                if (!usedElementRefs.add(step.getElementRef() + ":fill")) {
                    warnings.add("步骤 " + i + " 对 '" + step.getElementRef() + "' 重复 fill，请确认意图");
                }
            }
        }
    }

    private void validateAssertions(PlanIR.Plan plan,
                                     Set<String> availableElementIds,
                                     List<ValidationError> errors,
                                     List<String> warnings) {
        if (plan.getAssertions() == null) return;

        for (int i = 0; i < plan.getAssertions().size(); i++) {
            PlanIR.Assertion assertion = plan.getAssertions().get(i);
            String path = "$.assertions[" + i + "]";

            // B7: 需要 element_ref 的断言类型
            if (ASSERTION_TYPES_REQUIRING_ELEMENT_REF.contains(assertion.getType())) {
                if (assertion.getElementRef() == null) {
                    errors.add(new ValidationError(
                            "E_FIELD_MISSING", path + ".element_ref",
                            "assertion type='" + assertion.getType() + "' 要求 element_ref 字段",
                            "error",
                            "请为该断言指定要检查的元素的 element_ref"
                    ));
                }
            }

            // element_ref 存在性
            if (assertion.getElementRef() != null && availableElementIds != null) {
                if (!availableElementIds.contains(assertion.getElementRef())) {
                    String available = String.join(", ", availableElementIds);
                    errors.add(new ValidationError(
                            "E_REF_UNRESOLVED", path + ".element_ref",
                            "element_ref '" + assertion.getElementRef() + "' 在 snapshot 中不存在。可用: " + available,
                            "error",
                            "请从可用元素中选择正确的 element_ref"
                    ));
                }
            }
        }
    }

    private void validateSecurity(String planJson, List<ValidationError> errors) {
        String lower = planJson.toLowerCase();
        if (lower.contains("eval(") || lower.contains("javascript:") || lower.contains("new function(")) {
            errors.add(new ValidationError(
                    "E_SECURITY_VIOLATION", "$",
                    "Plan IR 包含禁止的代码执行模式",
                    "error",
                    null
            ));
        }
    }

    private boolean isUrlAllowed(String url, List<String> allowedDomains) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            String host = uri.getHost();
            if (host == null) return false;
            for (String domain : allowedDomains) {
                if (host.equals(domain) || host.endsWith("." + domain)) {
                    return true;
                }
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }

    // ════════════════ 结果数据结构 ════════════════

    @Getter
    @AllArgsConstructor
    public static class ValidationResult {
        private final List<ValidationError> errors;
        private final List<String> warnings;

        public boolean isValid() {
            return errors == null || errors.isEmpty();
        }

        /**
         * 将错误列表格式化为 JSON 数组（用于 Repair Loop 反馈给 LLM）
         */
        public String errorsToJson(ObjectMapper mapper) {
            try {
                return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(errors);
            } catch (Exception e) {
                return "[]";
            }
        }
    }

    @Getter
    @AllArgsConstructor
    public static class ValidationError {
        private final String code;
        private final String path;
        private final String message;
        private final String severity;
        private final String fixHint;
    }
}
