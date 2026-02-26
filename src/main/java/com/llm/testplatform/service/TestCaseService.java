package com.llm.testplatform.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.CreateTestCaseRequest;
import com.llm.testplatform.mapper.TestCaseMapper;
import com.llm.testplatform.model.TestCase;
import com.llm.testplatform.dsl.DslValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 测试用例服务
 */
@Service
@Slf4j
@Transactional
public class TestCaseService {

    private final TestCaseMapper testCaseMapper;
    private final DslValidator dslValidator;
    private final ObjectMapper objectMapper;

    public TestCaseService(TestCaseMapper testCaseMapper, DslValidator dslValidator, ObjectMapper objectMapper) {
        this.testCaseMapper = testCaseMapper;
        this.dslValidator = dslValidator;
        this.objectMapper = objectMapper;
    }

    public TestCase createTestCase(CreateTestCaseRequest request) {
        // 将表单的 name/id 注入 DSL JSON（DSL JSON 内部可能缺少这些字段）
        String enrichedDslJson = enrichDslJson(request.getDslJson(), request.getName());

        // 校验注入后的 DSL
        dslValidator.validateDslJson(enrichedDslJson);

        LocalDateTime now = LocalDateTime.now();
        TestCase testCase = TestCase.builder()
                .id(UUID.randomUUID().toString())
                .projectId(request.getProjectId())
                .name(request.getName())
                .description(request.getDescription())
                .tags(request.getTags())
                .version(1)
                .dslJson(enrichedDslJson)
                .createdAt(now)
                .updatedAt(now)
                .build();

        testCaseMapper.insert(testCase);
        log.info("测试用例已创建: testcaseId={}, name={}, version={}", testCase.getId(), testCase.getName(), testCase.getVersion());
        return testCase;
    }

    /**
     * 将表单字段注入 DSL JSON
     * 如果 DSL JSON 缺少 name/id 等字段，从请求表单中补充
     * 确保 DslValidator 验证时这些字段不为空
     */
    private String enrichDslJson(String dslJson, String formName) {
        try {
            Map<String, Object> dslMap = objectMapper.readValue(
                    dslJson, new TypeReference<LinkedHashMap<String, Object>>() {});

            // 如果 DSL JSON 缺少 name，用表单的 name 补充
            if (dslMap.get("name") == null || dslMap.get("name").toString().trim().isEmpty()) {
                dslMap.put("name", formName);
            }

            // 如果 DSL JSON 缺少 id，自动生成
            if (dslMap.get("id") == null || dslMap.get("id").toString().trim().isEmpty()) {
                dslMap.put("id", "tc-" + UUID.randomUUID().toString().substring(0, 8));
            }

            // 如果 DSL JSON 缺少 dsl_version，设置默认值
            if (dslMap.get("dsl_version") == null) {
                dslMap.put("dsl_version", "1.0");
            }

            return objectMapper.writeValueAsString(dslMap);
        } catch (Exception e) {
            log.warn("DSL JSON 补充字段失败，使用原始 JSON: {}", e.getMessage());
            return dslJson;
        }
    }

    public Optional<TestCase> getTestCaseById(String id) {
        return testCaseMapper.findById(id);
    }

    public List<TestCase> getTestCasesByProjectId(String projectId) {
        return testCaseMapper.findByProjectId(projectId);
    }

    public List<TestCase> getAllTestCases() {
        return testCaseMapper.findAll();
    }

    public void deleteTestCase(String id) {
        testCaseMapper.deleteById(id);
        log.info("测试用例已删除: testcaseId={}", id);
    }

    public TestCase updateTestCase(String id, TestCase updates) {
        Optional<TestCase> existing = testCaseMapper.findById(id);
        if (existing.isEmpty()) {
            throw new com.llm.testplatform.exception.ValidationException("测试用例不存在: " + id);
        }

        TestCase testCase = existing.get();

        if (updates.getName() != null) {
            testCase.setName(updates.getName());
        }
        if (updates.getDescription() != null) {
            testCase.setDescription(updates.getDescription());
        }
        if (updates.getTags() != null) {
            testCase.setTags(updates.getTags());
        }
        if (updates.getDslJson() != null) {
            String name = updates.getName() != null ? updates.getName() : testCase.getName();
            String enrichedDsl = enrichDslJson(updates.getDslJson(), name);
            dslValidator.validateDslJson(enrichedDsl);
            testCase.setDslJson(enrichedDsl);
        }
        testCase.setUpdatedAt(LocalDateTime.now());

        testCaseMapper.update(testCase);
        log.info("测试用例已更新: testcaseId={}, name={}", id, testCase.getName());
        return testCase;
    }
}

