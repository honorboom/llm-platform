package com.llm.testplatform.listener;

import com.llm.testplatform.model.Run;

/**
 * 执行完成回调接口
 * 当测试执行完成时，可以调用注册的回调来进行额外处理
 */
public interface ExecutionCallback {
    /**
     * 执行完成时被调用
     * @param runId 运行 ID
     * @param run 运行信息（包含最终状态和结果）
     */
    void onExecutionComplete(String runId, Run run);
}
