package com.llm.testplatform.controller;

import com.llm.testplatform.dto.CreateRunRequest;
import com.llm.testplatform.dto.RunResponse;
import com.llm.testplatform.model.Run;
import com.llm.testplatform.service.LlmService;
import com.llm.testplatform.service.RunService;
import com.llm.testplatform.service.WorkerService;
import com.llm.testplatform.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 运行 API 控制器
 */
@RestController
@RequestMapping("/api/runs")
@Slf4j
public class RunController {

    private final RunService runService;
    private final WorkerService workerService;
    private final LlmService llmService;

    public RunController(RunService runService, WorkerService workerService, LlmService llmService) {
        this.runService = runService;
        this.workerService = workerService;
        this.llmService = llmService;
    }

    @PostMapping
    public ResponseEntity<?> createRun(@RequestBody CreateRunRequest request) {
        try {
            // 校验请求
            if (request.getProjectId() == null || request.getProjectId().isEmpty()) {
                throw new ValidationException("projectId 不能为空");
            }

            // 检查是基于 intentText 还是 testcaseId
            if (request.getIntentText() != null && !request.getIntentText().isEmpty()) {
                // 基于意图文本生成 DSL
                log.info("基于意图文本创建运行: projectId={}, intent={}",
                         request.getProjectId(), request.getIntentText());
                Map<String, Object> result = llmService.createRunFromIntent(
                        request.getIntentText(),
                        request.getProjectId(),
                        request.getTestcaseName(),
                        request.getTestcaseDescription(),
                        request.getTestcaseTags(),
                        request.getSaveAsTestCase(),
                        request.getSnapshotId()
                );
                String runId = (String) result.get("runId");
                workerService.enqueueRun(runId);
                return ResponseEntity.status(HttpStatus.CREATED).body(result);
            } else if (request.getTestcaseId() != null && !request.getTestcaseId().isEmpty()) {
                // 使用已保存的测试用例
                log.info("基于测试用例创建运行: projectId={}, testcaseId={}",
                         request.getProjectId(), request.getTestcaseId());
                Run run = runService.createRun(request);
                workerService.enqueueRun(run.getId());
                return ResponseEntity.status(HttpStatus.CREATED).body(
                        Map.of("id", run.getId(), "status", run.getStatus())
                );
            } else {
                throw new ValidationException("intentText 或 testcaseId 必须提供其中一个");
            }
        } catch (ValidationException e) {
            log.warn("创建运行验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("创建运行异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取运行统计数据（必须在 /{id} 之前定义）
     */
    @GetMapping("/stats")
    public ResponseEntity<?> getStats(@RequestParam(required = false, defaultValue = "week") String range) {
        try {
            Map<String, Object> stats = runService.getStats(range);
            log.info("获取运行统计: range={}", range);
            return ResponseEntity.ok(stats);
        } catch (Exception e) {
            log.error("获取统计数据异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取结果统计
     */
    @GetMapping("/result-stats")
    public ResponseEntity<?> getResultStats() {
        try {
            Map<String, Object> stats = runService.getResultStats();
            log.info("获取结果统计");
            return ResponseEntity.ok(stats);
        } catch (Exception e) {
            log.error("获取结果统计异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取 Flaky 测试列表
     */
    @GetMapping("/flaky-list")
    public ResponseEntity<?> getFlakyList(@RequestParam(required = false, defaultValue = "7") int days,
                                         @RequestParam(required = false, defaultValue = "10") int limit) {
        try {
            List<?> flaky = runService.getFlakyList(days, limit);
            log.info("获取 Flaky 列表: days={}, limit={}", days, limit);
            return ResponseEntity.ok(flaky);
        } catch (Exception e) {
            log.error("获取 Flaky 列表异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取失败 Top 列表
     */
    @GetMapping("/failed-top")
    public ResponseEntity<?> getFailedTop(@RequestParam(required = false, defaultValue = "5") int limit) {
        try {
            List<?> failed = runService.getFailedTop(limit);
            log.info("获取失败 Top: limit={}", limit);
            return ResponseEntity.ok(failed);
        } catch (Exception e) {
            log.error("获取失败 Top 异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取单个运行详情
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> getRun(@PathVariable String id) {
        try {
            Optional<Run> run = runService.getRunById(id);
            if (run.isPresent()) {
                RunResponse response = mapToRunResponse(run.get());
                return ResponseEntity.ok(response);
            } else {
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            log.error("获取运行详情失败: runId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 列表所有运行或按项目/状态/结果过滤
     */
    @GetMapping
    public ResponseEntity<?> listRuns(@RequestParam(required = false) String projectId,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) String result) {
        try {
            List<Run> runs;
            if (projectId != null && !projectId.isEmpty()) {
                runs = runService.getRunsByProjectId(projectId);
            } else {
                runs = runService.getAllRuns();
            }

            if (status != null && !status.isEmpty()) {
                runs = runs.stream()
                        .filter(r -> r.getStatus().toString().equals(status))
                        .toList();
            }

            if (result != null && !result.isEmpty()) {
                runs = runs.stream()
                        .filter(r -> r.getResult() != null && r.getResult().toString().equals(result))
                        .toList();
            }

            log.info("列表运行: 总数={}, projectId={}, status={}, result={}", runs.size(), projectId, status, result);
            return ResponseEntity.ok(runs);
        } catch (Exception e) {
            log.error("列表运行异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取运行的步骤详情
     */
    @GetMapping("/{id}/steps")
    public ResponseEntity<?> getSteps(@PathVariable String id) {
        try {
            List<com.llm.testplatform.model.StepResult> steps = runService.getStepResults(id);
            log.info("获取运行步骤: runId={}, 步骤数={}", id, steps.size());
            return ResponseEntity.ok(steps);
        } catch (Exception e) {
            log.error("获取运行步骤异常: runId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取运行摘要
     */
    @GetMapping("/{id}/summary")
    public ResponseEntity<?> getSummary(@PathVariable String id) {
        try {
            Map<String, Object> summary = runService.getSummary(id);
            log.info("获取运行摘要: runId={}", id);
            return ResponseEntity.ok(summary);
        } catch (Exception e) {
            log.error("获取运行摘要异常: runId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取网络请求
     */
    @GetMapping("/{id}/network")
    public ResponseEntity<?> getNetwork(@PathVariable String id) {
        try {
            List<?> network = runService.getNetworkRequests(id);
            log.info("获取网络请求: runId={}", id);
            return ResponseEntity.ok(network);
        } catch (Exception e) {
            log.error("获取网络请求异常: runId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取工件
     */
    @GetMapping("/{id}/artifacts")
    public ResponseEntity<?> getArtifacts(@PathVariable String id) {
        try {
            List<?> artifacts = runService.getArtifacts(id);
            log.info("获取工件: runId={}", id);
            return ResponseEntity.ok(artifacts);
        } catch (Exception e) {
            log.error("获取工件异常: runId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 删除运行
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteRun(@PathVariable String id) {
        try {
            runService.deleteRun(id);
            log.info("运行已删除: runId={}", id);
            return ResponseEntity.ok(Map.of("message", "运行已删除"));
        } catch (Exception e) {
            log.error("删除运行异常: runId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 将 Run 模型转换为 RunResponse DTO
     */
    private RunResponse mapToRunResponse(Run run) {
        return RunResponse.builder()
                .id(run.getId())
                .projectId(run.getProjectId())
                .testcaseId(run.getTestcaseId())
                .status(run.getStatus().toString())
                .result(run.getResult() != null ? run.getResult().toString() : null)
                .createdAt(run.getCreatedAt() != null ? run.getCreatedAt().toString() : null)
                .startedAt(run.getStartedAt() != null ? run.getStartedAt().toString() : null)
                .endedAt(run.getEndedAt() != null ? run.getEndedAt().toString() : null)
                .llmPlan(run.getLlmPlanJson())
                .summary(run.getSummaryJson())
                .build();
    }
}
