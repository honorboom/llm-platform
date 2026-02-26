package com.llm.testplatform.engine.stage;

import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.RegisteredElement;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 页面快照分析 Stage 执行器
 *
 * type: snapshot.analyze
 *
 * 职责：对已捕获的快照执行深度分析，将元素注册到 ElementRegistry。
 * 与 snapshot.capture 的区别：capture 负责导航+基础提取，analyze 负责元素注册+语义分析。
 *
 * 输入参数：
 * - snapshot_id: 要分析的快照 ID（通常来自 snapshot.capture 的输出）
 *
 * 输出：
 * - snapshot_id: 快照 ID
 * - registered_elements: 注册到 ElementRegistry 的元素数量
 * - element_ids: 元素 ID 列表
 */
@Component
@Slf4j
public class SnapshotAnalyzeStageExecutor implements StageExecutor {

    private final ElementRegistry elementRegistry;

    public SnapshotAnalyzeStageExecutor(ElementRegistry elementRegistry) {
        this.elementRegistry = elementRegistry;
    }

    @Override
    public String getType() {
        return "snapshot.analyze";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            String snapshotId = getRequiredString(resolvedInput, "snapshot_id");
            log.info("[{}] snapshot.analyze 开始: snapshotId={}", context.runId(), snapshotId);

            // 查询该快照下已注册的元素
            List<RegisteredElement> elements = elementRegistry.findBySnapshotId(snapshotId);

            if (elements.isEmpty()) {
                log.warn("[{}] 快照下无已注册元素，可能需要在 capture 阶段完成元素注册: snapshotId={}",
                        context.runId(), snapshotId);
            }

            // 收集元素 ID
            List<String> elementIds = elements.stream()
                    .map(RegisteredElement::getElementId)
                    .toList();

            // 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("snapshot_id", snapshotId);
            output.put("registered_elements", elements.size());
            output.put("element_ids", elementIds);

            // 按标签分组统计
            Map<String, Integer> tagCounts = new HashMap<>();
            for (RegisteredElement element : elements) {
                String tag = element.getTag() != null ? element.getTag() : "unknown";
                tagCounts.merge(tag, 1, Integer::sum);
            }
            output.put("tag_distribution", tagCounts);

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] snapshot.analyze 完成: snapshotId={}, elements={}, timingMs={}",
                    context.runId(), snapshotId, elements.size(), timing);

            return StageResult.success(stageName, getType(), output, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] snapshot.analyze 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), "UNKNOWN", timing);
        }
    }

    private String getRequiredString(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) {
            throw new ExecutionException("snapshot.analyze 缺少必需参数: " + key);
        }
        return value.toString().trim();
    }
}
