package com.llm.testplatform.engine;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 变量解析器
 *
 * 支持的变量引用语法：
 * - ${workflow.variables.xxx}       → 引用 Workflow 全局变量
 * - ${stage_output_ref.field}       → 引用前序阶段输出
 * - ${testcase.config.xxx}          → 引用 TestCase 配置
 * - ${testcase.data.xxx}            → 引用 TestCase 数据
 * - ${vault:xxx}                    → 引用 Vault 凭据（运行时解析）
 * - ${env.xxx}                      → 引用环境变量
 *
 * 禁止：表达式求值、函数调用、条件分支（V1）
 */
@Component
@Slf4j
public class VariableResolver {

    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^}]+)}");

    /**
     * 解析变量上下文
     * 存储分层的变量空间，支持 stage output 注册
     */
    public static class VariableContext {
        private final Map<String, Object> globalVars;
        private final Map<String, Map<String, Object>> stageOutputs;
        private final Map<String, Object> envVars;

        public VariableContext(Map<String, Object> workflowVariables) {
            this.globalVars = workflowVariables != null ? new HashMap<>(workflowVariables) : new HashMap<>();
            this.stageOutputs = new HashMap<>();
            this.envVars = new HashMap<>();
        }

        /** 注册一个 stage 的输出，后续 stage 可通过 ${outputAs.field} 引用 */
        public void registerStageOutput(String outputAs, Map<String, Object> output) {
            if (outputAs != null && output != null) {
                stageOutputs.put(outputAs, output);
            }
        }

        /** 设置环境变量 */
        public void setEnvVar(String key, Object value) {
            envVars.put(key, value);
        }

        /** 获取所有已注册的 stage 输出名 */
        public Set<String> getStageOutputNames() {
            return stageOutputs.keySet();
        }
    }

    /**
     * 解析 Map 中的所有变量引用
     */
    public Map<String, Object> resolveMap(Map<String, Object> input, VariableContext ctx) {
        if (input == null) return new HashMap<>();
        Map<String, Object> result = new HashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            result.put(entry.getKey(), resolveValue(entry.getValue(), ctx));
        }
        return result;
    }

    /**
     * 解析单个值中的变量引用
     */
    @SuppressWarnings("unchecked")
    public Object resolveValue(Object value, VariableContext ctx) {
        if (value == null) return null;

        if (value instanceof String str) {
            return resolveString(str, ctx);
        } else if (value instanceof Map) {
            return resolveMap((Map<String, Object>) value, ctx);
        } else if (value instanceof List) {
            return ((List<Object>) value).stream()
                    .map(v -> resolveValue(v, ctx))
                    .toList();
        }
        return value;
    }

    /**
     * 解析字符串中的变量引用
     * 如果整个字符串是单个变量引用（如 "${capture_result.snapshot_id}"），返回原始类型
     * 如果包含多个或混合文本，返回拼接后的字符串
     */
    public String resolveString(String template, VariableContext ctx) {
        if (template == null) return null;
        if (!template.contains("${")) return template;

        Matcher matcher = VARIABLE_PATTERN.matcher(template);
        StringBuilder result = new StringBuilder();
        int lastEnd = 0;

        while (matcher.find()) {
            result.append(template, lastEnd, matcher.start());
            String varPath = matcher.group(1);
            Object resolved = resolveVariablePath(varPath, ctx);
            result.append(resolved != null ? resolved.toString() : matcher.group(0));
            lastEnd = matcher.end();
        }
        result.append(template.substring(lastEnd));

        return result.toString();
    }

    /**
     * 解析变量路径
     */
    @SuppressWarnings("unchecked")
    private Object resolveVariablePath(String path, VariableContext ctx) {
        if (path == null || path.isEmpty()) return null;

        // vault:xxx → Vault 引用（V1: 从环境变量读取）
        if (path.startsWith("vault:")) {
            String key = path.substring("vault:".length());
            String envValue = System.getenv(key);
            if (envValue != null) return envValue;
            return ctx.envVars.get(key);
        }

        // env.xxx → 环境变量
        if (path.startsWith("env.")) {
            String key = path.substring("env.".length());
            String envValue = System.getenv(key);
            if (envValue != null) return envValue;
            return ctx.envVars.get(key);
        }

        // workflow.variables.xxx → Workflow 全局变量
        if (path.startsWith("workflow.variables.")) {
            String key = path.substring("workflow.variables.".length());
            return getNestedValue(ctx.globalVars, key);
        }

        // testcase → 特殊引用（指向 testcase 块本身）
        if (path.equals("testcase")) {
            return "${testcase}"; // 占位符，由 WorkflowEngine 特殊处理
        }

        // testcase.config.xxx → TestCase 配置引用
        if (path.startsWith("testcase.config.") || path.startsWith("testcase.data.")) {
            // 这些在 TestCase 执行阶段由 Runner 解析
            return "${" + path + "}";
        }

        // stage_output.field → Stage 输出引用
        String[] parts = path.split("\\.", 2);
        if (parts.length == 2 && ctx.stageOutputs.containsKey(parts[0])) {
            Map<String, Object> stageOutput = ctx.stageOutputs.get(parts[0]);
            return getNestedValue(stageOutput, parts[1]);
        }

        // 直接在全局变量中查找
        if (ctx.globalVars.containsKey(path)) {
            return ctx.globalVars.get(path);
        }

        log.debug("变量未解析: ${{}}", path);
        return null;
    }

    /**
     * 获取嵌套值（支持点分隔路径）
     */
    @SuppressWarnings("unchecked")
    private Object getNestedValue(Map<String, Object> map, String path) {
        if (map == null || path == null) return null;

        String[] keys = path.split("\\.");
        Object current = map;

        for (String key : keys) {
            if (current instanceof Map) {
                current = ((Map<String, Object>) current).get(key);
            } else {
                return null;
            }
        }
        return current;
    }
}
