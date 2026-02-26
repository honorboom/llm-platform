package com.llm.testplatform.dsl;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * DSL 测试用例执行结果
 *
 * 包含：
 * - 总体执行状态
 * - 各个步骤的执行结果
 * - 错误信息和日志
 * - 执行耗时统计
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DslExecutionResult {

    /**
     * 执行状态枚举
     */
    public enum ExecutionStatus {
        RUNNING("运行中"),
        PASSED("通过"),
        FAILED("失败"),
        SKIPPED("跳过"),
        TIMEOUT("超时");

        private final String description;

        ExecutionStatus(String description) {
            this.description = description;
        }

        public String getDescription() {
            return description;
        }
    }

    // 基本信息
    private String testCaseId;
    private String testCaseName;
    private String runId;

    // 执行状态
    private ExecutionStatus status = ExecutionStatus.RUNNING;
    private String error;
    private String errorStackTrace;

    // 步骤统计
    private int stepsTotal = 0;
    private int stepsPassed = 0;
    private int stepsFailed = 0;
    private int stepsSkipped = 0;

    // 时间统计（单位：毫秒）
    private long startTime;
    private long endTime;
    private long durationMs = 0;

    // 步骤执行结果列表
    private List<StepResult> stepResults = new ArrayList<>();

    // 截图和日志
    private List<String> screenshotPaths = new ArrayList<>();
    private List<String> logs = new ArrayList<>();

    // 自定义数据
    private Object customData;

    /**
     * 单个步骤的执行结果
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StepResult {
        private String stepId;
        private String type;  // 步骤类型（如 ui.click）
        private String status;  // PASSED, FAILED, SKIPPED
        private String error;   // 错误信息
        private long durationMs = 0;  // 执行耗时
        private Object resultData;  // 步骤返回的数据
        private String screenshot;  // 步骤执行后的截图路径
    }

    /**
     * 计算执行耗时
     */
    public void calculateDuration() {
        if (startTime > 0 && endTime > 0) {
            this.durationMs = endTime - startTime;
        }
    }

    /**
     * 检查是否成功
     */
    public boolean isSuccess() {
        return status == ExecutionStatus.PASSED;
    }

    /**
     * 获取失败步骤数
     */
    public int getStepsFailed() {
        return (int) stepResults.stream()
                .filter(s -> "FAILED".equals(s.status))
                .count();
    }

    /**
     * 获取跳过的步骤数
     */
    public int getStepsSkipped() {
        return (int) stepResults.stream()
                .filter(s -> "SKIPPED".equals(s.status))
                .count();
    }

    /**
     * 更新步骤统计
     */
    public void updateStepStatistics() {
        this.stepsTotal = stepResults.size();
        this.stepsPassed = (int) stepResults.stream().filter(s -> "PASSED".equals(s.status)).count();
        this.stepsFailed = getStepsFailed();
        this.stepsSkipped = getStepsSkipped();
    }
}
