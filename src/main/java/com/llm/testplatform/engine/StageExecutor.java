package com.llm.testplatform.engine;

import com.llm.testplatform.dsl.UnifiedDslSchema;

import java.util.Map;

/**
 * Stage 执行器接口
 *
 * 每种 stage type 对应一个实现类。
 * WorkflowEngine 根据 stage.type 分发到对应的 StageExecutor。
 */
public interface StageExecutor {

    /**
     * 返回此执行器支持的 stage type
     * 例如："snapshot.capture", "snapshot.analyze", "testcase.execute"
     */
    String getType();

    /**
     * 执行 stage
     *
     * @param stage         Stage 定义
     * @param resolvedInput 变量已解析的输入参数
     * @param context       执行上下文（包含 projectId、runId 等）
     * @return Stage 执行结果
     */
    StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                        StageExecutionContext context);

    /**
     * Stage 执行上下文
     */
    record StageExecutionContext(
            String projectId,
            String runId,
            String workflowExecutionId,
            String sessionId,
            /** 完整的 UnifiedDsl（testcase.execute stage 需要） */
            UnifiedDslSchema.UnifiedDsl fullDsl
    ) {}
}
