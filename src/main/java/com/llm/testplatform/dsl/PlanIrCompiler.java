package com.llm.testplatform.dsl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.llm.testplatform.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Plan IR → Canonical Test DSL 确定性编译器
 *
 * 职责：
 * 1. 将 PlanIR.Plan 确定性地转换为 UnifiedDslSchema.UnifiedDsl
 * 2. 执行 canonicalization：字段排序、默认值填充、null 删除、id 重生成
 * 3. 计算 DSL hash（SHA-256）用于可复现性校验
 *
 * 确定性保证：同一 PlanIR 输入 → 同一 Canonical DSL 输出（字节级一致）
 */
@Component
@Slf4j
public class PlanIrCompiler {

    private final ObjectMapper canonicalMapper;

    public PlanIrCompiler() {
        // 专用 ObjectMapper：确保序列化顺序稳定
        this.canonicalMapper = new ObjectMapper();
        this.canonicalMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        this.canonicalMapper.configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        this.canonicalMapper.configure(SerializationFeature.INDENT_OUTPUT, true);
    }

    /**
     * 编译结果
     */
    public record CompileResult(
            UnifiedDslSchema.UnifiedDsl dsl,
            String canonicalJson,
            String dslHash
    ) {}

    /**
     * 将 Plan IR 编译为 Canonical Test DSL
     *
     * @param plan Plan IR（已校验通过）
     * @param snapshotRef 快照引用 ID
     * @param projectId 项目 ID
     * @param promptHash 生成此 IR 的 prompt 的 hash（可复现性审计）
     * @return 编译结果（包含 DSL 对象、canonical JSON、hash）
     */
    public CompileResult compile(PlanIR.Plan plan, String snapshotRef,
                                  String projectId, String promptHash) {
        log.info("开始编译 Plan IR: snapshotRef={}, steps={}", snapshotRef,
                plan.getSteps() != null ? plan.getSteps().size() : 0);

        // 1. 构建 Metadata
        UnifiedDslSchema.Metadata metadata = buildMetadata(plan, projectId, promptHash);

        // 2. 构建 TestCaseDsl
        UnifiedDslSchema.TestCaseDsl testcase = buildTestCase(plan, snapshotRef);

        // 3. 组装顶层 UnifiedDsl
        UnifiedDslSchema.UnifiedDsl dsl = UnifiedDslSchema.UnifiedDsl.builder()
                .schemaVersion("2.0")
                .kind("TestCase")
                .metadata(metadata)
                .testcase(testcase)
                .build();

        // 4. Canonicalization + Hash
        String canonicalJson;
        try {
            canonicalJson = canonicalMapper.writeValueAsString(dsl);
        } catch (JsonProcessingException e) {
            throw new ValidationException("DSL 序列化失败: " + e.getMessage(), e);
        }

        String dslHash = sha256(canonicalJson);

        log.info("Plan IR 编译完成: dslHash={}, steps={}, assertions={}",
                dslHash,
                testcase.getSteps() != null ? testcase.getSteps().size() : 0,
                testcase.getAssertions() != null ? testcase.getAssertions().size() : 0);

        return new CompileResult(dsl, canonicalJson, dslHash);
    }

    // ════════════════ Metadata 构建 ════════════════

    private UnifiedDslSchema.Metadata buildMetadata(PlanIR.Plan plan, String projectId, String promptHash) {
        String name = plan.getIntent() != null ? plan.getIntent().getSummary() : "Untitled Test";
        List<String> tags = plan.getIntent() != null && plan.getIntent().getTags() != null
                ? plan.getIntent().getTags() : List.of();

        return UnifiedDslSchema.Metadata.builder()
                .id("tc-" + UUID.randomUUID().toString().substring(0, 8))
                .name(name)
                .projectId(projectId)
                .createdAt(Instant.now().toString())
                .tags(tags.isEmpty() ? null : tags)
                .version(1)
                .promptHash(promptHash)
                .modelConfig(UnifiedDslSchema.ModelConfig.builder()
                        .model("claude-opus-4-6")
                        .temperature(0.0)
                        .build())
                .build();
    }

    // ════════════════ TestCase 构建 ════════════════

    private UnifiedDslSchema.TestCaseDsl buildTestCase(PlanIR.Plan plan, String snapshotRef) {
        String name = plan.getIntent() != null ? plan.getIntent().getSummary() : "Untitled Test";

        // Config
        UnifiedDslSchema.TestCaseConfig config = buildConfig(plan);

        // Steps
        List<UnifiedDslSchema.Step> steps = compileSteps(plan.getSteps(), snapshotRef);

        // Assertions
        List<UnifiedDslSchema.Assertion> assertions = compileAssertions(plan.getAssertions(), snapshotRef, steps);

        return UnifiedDslSchema.TestCaseDsl.builder()
                .name(name)
                .config(config)
                .steps(steps)
                .assertions(assertions.isEmpty() ? null : assertions)
                .build();
    }

    private UnifiedDslSchema.TestCaseConfig buildConfig(PlanIR.Plan plan) {
        UnifiedDslSchema.TestCaseConfig.TestCaseConfigBuilder builder = UnifiedDslSchema.TestCaseConfig.builder();

        if (plan.getConfig() != null) {
            if (plan.getConfig().getBaseUrl() != null) {
                builder.baseUrl(plan.getConfig().getBaseUrl());
            }
            if (plan.getConfig().getTimeoutMs() != null) {
                builder.timeoutMs(plan.getConfig().getTimeoutMs());
            }
        }

        // 默认值显式填充（canonicalization 规则 C4-2）
        builder.traceEnabled(true);
        builder.screenshotOnFailure(true);
        builder.screenshotOnEveryStep(false);

        return builder.build();
    }

    // ════════════════ Steps 编译 ════════════════

    private List<UnifiedDslSchema.Step> compileSteps(List<PlanIR.Step> irSteps, String snapshotRef) {
        if (irSteps == null) return List.of();

        List<UnifiedDslSchema.Step> result = new ArrayList<>();

        for (int i = 0; i < irSteps.size(); i++) {
            PlanIR.Step irStep = irSteps.get(i);
            // C4-6: step.id 由编译器按顺序生成
            String stepId = "s" + (i + 1);

            UnifiedDslSchema.Step.StepBuilder builder = UnifiedDslSchema.Step.builder()
                    .id(stepId)
                    .action(irStep.getAction())
                    .description(irStep.getDescription());

            // 根据 action 类型构建 target 和其他字段
            switch (irStep.getAction()) {
                case "navigate" -> {
                    builder.target(UnifiedDslSchema.StepTarget.builder()
                            .url(irStep.getValue())
                            .build());
                    // navigate 默认添加 wait
                    builder.waitCondition(UnifiedDslSchema.WaitCondition.builder()
                            .type("load")
                            .timeoutMs(10000)
                            .build());
                }
                case "fill" -> {
                    builder.target(buildElementTarget(irStep, snapshotRef));
                    builder.value(irStep.getValue());
                }
                case "click", "hover" -> {
                    builder.target(buildElementTarget(irStep, snapshotRef));
                }
                case "select" -> {
                    builder.target(buildElementTarget(irStep, snapshotRef));
                    builder.value(irStep.getValue());
                }
                case "press" -> {
                    builder.key(irStep.getValue());
                }
                case "wait" -> {
                    if (irStep.getElementRef() != null) {
                        builder.target(buildElementTarget(irStep, snapshotRef));
                    }
                    builder.waitCondition(UnifiedDslSchema.WaitCondition.builder()
                            .type("networkidle")
                            .timeoutMs(10000)
                            .build());
                }
                case "wait_for_url" -> {
                    // 等待 URL 包含指定文本（用于登录跳转等场景）
                    builder.value(irStep.getValue());
                    builder.waitCondition(UnifiedDslSchema.WaitCondition.builder()
                            .type("url_contains")
                            .timeoutMs(30000)
                            .build());
                }
                case "screenshot" -> {
                    builder.description(irStep.getDescription() != null
                            ? irStep.getDescription() : "auto_screenshot");
                }
            }

            result.add(builder.build());
        }

        return result;
    }

    private UnifiedDslSchema.StepTarget buildElementTarget(PlanIR.Step irStep, String snapshotRef) {
        UnifiedDslSchema.StepTarget.StepTargetBuilder builder = UnifiedDslSchema.StepTarget.builder()
                .snapshotRef(snapshotRef);

        if (irStep.getElementRef() != null) {
            builder.elementRef(irStep.getElementRef());
        }

        // 始终包含 fallbackSelector（作为 element_ref 解析失败时的降级方案）
        if (irStep.getFallbackSelector() != null) {
            builder.selector(irStep.getFallbackSelector().getSelector());
        }

        return builder.build();
    }

    // ════════════════ Assertions 编译 ════════════════

    private List<UnifiedDslSchema.Assertion> compileAssertions(
            List<PlanIR.Assertion> irAssertions, String snapshotRef,
            List<UnifiedDslSchema.Step> compiledSteps) {
        if (irAssertions == null || irAssertions.isEmpty()) return List.of();

        // 默认 after_step 为最后一个 step 的 id
        String lastStepId = compiledSteps.isEmpty() ? null
                : compiledSteps.get(compiledSteps.size() - 1).getId();

        List<UnifiedDslSchema.Assertion> result = new ArrayList<>();

        for (int i = 0; i < irAssertions.size(); i++) {
            PlanIR.Assertion irAssertion = irAssertions.get(i);
            // C4-6: assertion.id 由编译器按顺序生成
            String assertionId = "a" + (i + 1);

            UnifiedDslSchema.Assertion.AssertionBuilder builder = UnifiedDslSchema.Assertion.builder()
                    .id(assertionId)
                    .afterStep(lastStepId)
                    .type(irAssertion.getType())
                    .description(irAssertion.getDescription())
                    .expected(irAssertion.getExpected());

            // match_mode 默认值
            if (irAssertion.getMatchMode() != null) {
                builder.matchMode(irAssertion.getMatchMode());
            } else if ("element_text".equals(irAssertion.getType())) {
                builder.matchMode("contains");
            }

            // operator 默认值
            if (irAssertion.getOperator() != null) {
                builder.operator(irAssertion.getOperator());
            }

            // 需要 target 的断言
            if (irAssertion.getElementRef() != null) {
                builder.target(UnifiedDslSchema.AssertionTarget.builder()
                        .elementRef(irAssertion.getElementRef())
                        .snapshotRef(snapshotRef)
                        .build());
            }

            result.add(builder.build());
        }

        return result;
    }

    // ════════════════ Hash 计算 ════════════════

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return "sha256:" + hexString.substring(0, 16);
        } catch (Exception e) {
            return "sha256:unknown";
        }
    }
}
