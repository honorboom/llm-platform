package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/**
 * 创建运行请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateRunRequest {
    private String projectId;
    private String testcaseId; // 可为空
    private String intentText; // 中文意图描述，用于 LLM 生成 DSL
    private String triggeredBy; // manual, chat, ci, api

    // 新增字段：保存生成的测试用例
    private Boolean saveAsTestCase; // 是否将生成的 DSL 保存为测试用例
    private String testcaseName; // 测试用例名称
    private String testcaseDescription; // 测试用例描述
    private List<String> testcaseTags; // 测试用例标签

    // 新增字段：页面快照（用于 Plan IR 管线）
    private String snapshotId; // 页面快照 ID，提供时走 tool_use 新管线

    // 新增字段：选择 worker
    private String workerId; // 指定的 worker ID
}
