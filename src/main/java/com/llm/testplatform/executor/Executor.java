package com.llm.testplatform.executor;

import com.llm.testplatform.dto.TestDsl;
import com.llm.testplatform.model.StepResult;

import java.util.Map;

/**
 * 执行器接口
 */
public interface Executor {
    /**
     * 判断此执行器是否支持该步骤类型
     */
    boolean supports(String stepType);

    /**
     * 执行步骤
     */
    StepResult execute(String runId, TestDsl.Step step, Map<String, Object> data) throws Exception;

    /**
     * 清理资源（如关闭浏览器）
     */
    void cleanup(String runId) throws Exception;
}
