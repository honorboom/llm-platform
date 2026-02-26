package com.llm.testplatform.controller;

import com.llm.testplatform.dto.CreateTestCaseRequest;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.model.TestCase;
import com.llm.testplatform.service.TestCaseService;
import com.llm.testplatform.dsl.DslValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 测试用例 API 控制器
 */
@RestController
@RequestMapping("/api/testcases")
@Slf4j
public class TestCaseController {

    private final TestCaseService testCaseService;
    private final DslValidator dslValidator;

    public TestCaseController(TestCaseService testCaseService, DslValidator dslValidator) {
        this.testCaseService = testCaseService;
        this.dslValidator = dslValidator;
    }

    @PostMapping("/validate")
    public ResponseEntity<?> validateDsl(@RequestBody Map<String, String> request) {
        try {
            String dslJson = request.get("dslJson");
            dslValidator.validateDslJson(dslJson);
            log.info("DSL 验证通过");
            return ResponseEntity.ok(Map.of("valid", true));
        } catch (ValidationException e) {
            log.warn("DSL 验证失败: {}", e.getMessage());
            return ResponseEntity.ok(Map.of("valid", false, "errors", List.of(e.getMessage())));
        } catch (Exception e) {
            log.error("DSL 验证异常", e);
            return ResponseEntity.ok(Map.of("valid", false, "errors", List.of(e.getMessage())));
        }
    }

    @PostMapping
    public ResponseEntity<?> createTestCase(@RequestBody CreateTestCaseRequest request) {
        try {
            // 校验请求
            if (request.getName() == null || request.getName().isEmpty()) {
                throw new ValidationException("测试用例名称不能为空");
            }
            if (request.getDslJson() == null || request.getDslJson().isEmpty()) {
                throw new ValidationException("DSL 不能为空");
            }

            TestCase testCase = testCaseService.createTestCase(request);
            log.info("测试用例已创建: testcaseId={}, name={}", testCase.getId(), testCase.getName());
            return ResponseEntity.status(HttpStatus.CREATED).body(testCase);
        } catch (ValidationException e) {
            log.warn("创建测试用例验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("创建测试用例异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<?> listTestCases(@RequestParam(required = false) String projectId) {
        try {
            List<TestCase> testCases;
            if (projectId != null && !projectId.isEmpty()) {
                testCases = testCaseService.getTestCasesByProjectId(projectId);
            } else {
                // 返回所有测试用例
                testCases = testCaseService.getAllTestCases();
            }
            log.info("列表测试用例: 总数={}, projectId={}", testCases.size(), projectId);
            return ResponseEntity.ok(testCases);
        } catch (Exception e) {
            log.error("列表测试用例异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getTestCase(@PathVariable String id) {
        try {
            Optional<TestCase> testCase = testCaseService.getTestCaseById(id);
            if (testCase.isPresent()) {
                log.info("获取测试用例: testcaseId={}", id);
                return ResponseEntity.ok(testCase.get());
            } else {
                log.warn("测试用例不存在: testcaseId={}", id);
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            log.error("获取测试用例异常: testcaseId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteTestCase(@PathVariable String id) {
        try {
            testCaseService.deleteTestCase(id);
            log.info("测试用例已删除: testcaseId={}", id);
            return ResponseEntity.ok(Map.of("message", "测试用例已删除"));
        } catch (Exception e) {
            log.error("删除测试用例异常: testcaseId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateTestCase(@PathVariable String id, @RequestBody TestCase request) {
        try {
            TestCase updated = testCaseService.updateTestCase(id, request);
            log.info("测试用例已更新: testcaseId={}, name={}", id, updated.getName());
            return ResponseEntity.ok(updated);
        } catch (ValidationException e) {
            log.warn("更新测试用例验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("更新测试用例异常: testcaseId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}