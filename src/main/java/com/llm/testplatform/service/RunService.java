package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.CreateRunRequest;
import com.llm.testplatform.mapper.RunMapper;
import com.llm.testplatform.mapper.StepResultMapper;
import com.llm.testplatform.mapper.ArtifactMapper;
import com.llm.testplatform.model.Artifact;
import com.llm.testplatform.model.Run;
import com.llm.testplatform.model.StepResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.*;

/**
 * 测试运行服务
 */
@Service
@Slf4j
@Transactional
public class RunService {

    private final RunMapper runMapper;
    private final StepResultMapper stepResultMapper;
    private final ObjectMapper objectMapper;
    private final ArtifactMapper artifactMapper;

    public RunService(RunMapper runMapper, StepResultMapper stepResultMapper,
                      ObjectMapper objectMapper, ArtifactMapper artifactMapper) {
        this.runMapper = runMapper;
        this.stepResultMapper = stepResultMapper;
        this.objectMapper = objectMapper;
        this.artifactMapper = artifactMapper;
    }

    /**
     * 创建新的运行
     */
    public Run createRun(CreateRunRequest request) {
        LocalDateTime now = LocalDateTime.now();
        Run run = Run.builder()
                .id(UUID.randomUUID().toString())
                .projectId(request.getProjectId())
                .testcaseId(request.getTestcaseId())
                .status(Run.RunStatus.QUEUED)
                .result(null)
                .durationMs(0L)
                .triggeredBy(request.getTriggeredBy() != null ? request.getTriggeredBy() : "manual")
                .createdAt(now)
                .updatedAt(now)
                .build();

        runMapper.insert(run);
        log.info("运行已创建: runId={}, projectId={}, status=QUEUED", run.getId(), run.getProjectId());
        return run;
    }

    /**
     * 更新运行状态
     */
    public void updateRunStatus(String runId, Run.RunStatus status) {
        Optional<Run> runOpt = runMapper.findById(runId);
        if (runOpt.isPresent()) {
            Run run = runOpt.get();
            run.setStatus(status);
            if (Run.RunStatus.RUNNING.equals(status)) {
                run.setStartedAt(LocalDateTime.now());
            } else if (Run.RunStatus.DONE.equals(status) || Run.RunStatus.ERROR.equals(status)) {
                run.setEndedAt(LocalDateTime.now());
            }
            runMapper.update(run);
            log.info("运行状态已更新: runId={}, status={}", runId, status);
        }
    }

    /**
     * 更新运行结果
     */
    public void updateRunResult(String runId, Run.RunResult result, String summary) {
        Optional<Run> runOpt = runMapper.findById(runId);
        if (runOpt.isPresent()) {
            Run run = runOpt.get();
            run.setResult(result);
            run.setSummaryJson(summary);
            run.setStatus(Run.RunStatus.DONE);
            run.setEndedAt(LocalDateTime.now());
            runMapper.update(run);
            log.info("运行结果已更新: runId={}, result={}", runId, result);
        }
    }

    /**
     * 获取运行详情
     */
    public Optional<Run> getRunById(String id) {
        return runMapper.findById(id);
    }

    /**
     * 获取项目的所有运行
     */
    public List<Run> getRunsByProjectId(String projectId) {
        return runMapper.findByProjectId(projectId);
    }

    /**
     * 获取所有运行
     */
    public List<Run> getAllRuns() {
        return runMapper.findAll();
    }

    /**
     * 获取等待执行的运行
     */
    public List<Run> getQueuedRuns() {
        return runMapper.findByStatus(Run.RunStatus.QUEUED.toString());
    }

    /**
     * 添加步骤结果
     */
    public StepResult addStepResult(String runId, StepResult stepResult) {
        stepResult.setId(UUID.randomUUID().toString());
        stepResult.setRunId(runId);
        stepResult.setCreatedAt(LocalDateTime.now());
        stepResultMapper.insert(stepResult);
        return stepResult;
    }

    /**
     * 获取运行的所有步骤结果
     */
    public List<StepResult> getStepResults(String runId) {
        return stepResultMapper.findByRunId(runId);
    }

    /**
     * 更新运行的 LLM 生成的 DSL
     */
    public void updateRunLlmPlan(String runId, String llmPlanJson) {
        Optional<Run> runOpt = runMapper.findById(runId);
        if (runOpt.isPresent()) {
            Run run = runOpt.get();
            run.setLlmPlanJson(llmPlanJson);
            runMapper.update(run);
            log.info("运行 LLM 计划已更新: runId={}", runId);
        }
    }

    /**
     * 更新运行关联的测试用例
     */
    public void updateRunTestCase(String runId, String testcaseId) {
        Optional<Run> runOpt = runMapper.findById(runId);
        if (runOpt.isPresent()) {
            Run run = runOpt.get();
            run.setTestcaseId(testcaseId);
            runMapper.update(run);
            log.info("运行测试用例已更新: runId={}, testcaseId={}", runId, testcaseId);
        }
    }

    /**
     * 删除运行
     */
    public void deleteRun(String id) {
        runMapper.deleteById(id);
        log.info("运行已删除: runId={}", id);
    }

    /**
     * 获取统计数据
     */
    public Map<String, Object> getStats(String range) {
        List<Run> runs = getAllRuns();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startTime;

        if ("today".equals(range)) {
            startTime = now.toLocalDate().atStartOfDay();
        } else if ("week".equals(range)) {
            startTime = now.minusWeeks(1);
        } else if ("month".equals(range)) {
            startTime = now.minusMonths(1);
        } else {
            startTime = now.minusWeeks(1); // 默认一周
        }

        List<Run> filteredRuns = runs.stream()
                .filter(r -> r.getCreatedAt() != null && r.getCreatedAt().isAfter(startTime))
                .toList();

        long total = filteredRuns.size();
        long passed = filteredRuns.stream()
                .filter(r -> Run.RunResult.PASS.equals(r.getResult()))
                .count();
        long failed = filteredRuns.stream()
                .filter(r -> Run.RunResult.FAIL.equals(r.getResult()))
                .count();
        long error = filteredRuns.stream()
                .filter(r -> Run.RunResult.ERROR.equals(r.getResult()))
                .count();
        long running = filteredRuns.stream()
                .filter(r -> Run.RunStatus.RUNNING.equals(r.getStatus()))
                .count();
        long queued = filteredRuns.stream()
                .filter(r -> Run.RunStatus.QUEUED.equals(r.getStatus()))
                .count();
        long done = filteredRuns.stream()
                .filter(r -> Run.RunStatus.DONE.equals(r.getStatus()))
                .count();

        return Map.of(
                "total", total,
                "done", done,
                "passed", passed,
                "failed", failed,
                "error", error,
                "running", running,
                "queued", queued,
                "passRate", total > 0 ? String.format("%.2f%%", (passed * 100.0 / total)) : "0%",
                "range", range
        );
    }

    /**
     * 获取结果统计
     */
    public Map<String, Object> getResultStats() {
        List<Run> runs = getAllRuns();
        long passed = runs.stream().filter(r -> Run.RunResult.PASS.equals(r.getResult())).count();
        long failed = runs.stream().filter(r -> Run.RunResult.FAIL.equals(r.getResult())).count();
        long error = runs.stream().filter(r -> Run.RunResult.ERROR.equals(r.getResult())).count();
        long total = runs.size();
        double passRate = total > 0 ? (passed * 100.0 / total) : 0;

        return Map.of(
                "pass_count", passed,
                "fail_count", failed,
                "error", error,
                "total", total,
                "pass_rate", Math.round(passRate * 100.0) / 100.0
        );
    }

    /**
     * 获取运行摘要
     */
    public Map<String, Object> getSummary(String runId) {
        Optional<Run> runOpt = runMapper.findById(runId);
        if (runOpt.isPresent()) {
            Run run = runOpt.get();

            // 尝试解析 summaryJson
            Map<String, Object> summary = new java.util.HashMap<>();
            if (run.getSummaryJson() != null) {
                try {
                    summary = objectMapper.readValue(run.getSummaryJson(), Map.class);
                } catch (Exception e) {
                    log.warn("解析 summaryJson 失败: {}", e.getMessage());
                }
            }

            // 尝试解析 budgetUsedJson
            Map<String, Object> budgetUsed = new java.util.HashMap<>();
            if (run.getBudgetUsedJson() != null) {
                try {
                    budgetUsed = objectMapper.readValue(run.getBudgetUsedJson(), Map.class);
                } catch (Exception e) {
                    log.warn("解析 budgetUsedJson 失败: {}", e.getMessage());
                }
            }

            // 设置默认值
            Map<String, Object> result = new java.util.HashMap<>();
            result.put("pass_count", summary.getOrDefault("pass_count", 0));
            result.put("fail_count", summary.getOrDefault("fail_count", 0));
            result.put("total_steps", summary.getOrDefault("total_steps", 0));
            result.put("assertions_passed", summary.getOrDefault("assertions_passed", 0));
            result.put("total_assertions", summary.getOrDefault("total_assertions", 0));
            result.put("duration_ms", run.getDurationMs() != null ? run.getDurationMs() : 0);
            result.put("first_failure_step_id", summary.getOrDefault("first_failure_step_id", null));
            result.put("error_message", summary.getOrDefault("error_message", null));

            // 设置预算使用情况
            Map<String, Object> finalBudget = new java.util.HashMap<>(budgetUsed);
            finalBudget.putIfAbsent("steps_used", 0);
            finalBudget.putIfAbsent("time_used_sec", 0);
            finalBudget.putIfAbsent("api_calls_used", 0);
            finalBudget.putIfAbsent("max_steps", 1000);
            finalBudget.putIfAbsent("max_time_sec", 3600);
            finalBudget.putIfAbsent("max_api_calls", 100);
            result.put("budgets_used", finalBudget);

            return result;
        }
        return Map.of();
    }

    /**
     * 获取网络请求
     * 从 step_results 的 output 字段提取网络数据，转换为前端期望的格式
     */
    public List<Map<String, Object>> getNetworkRequests(String runId) {
        List<StepResult> steps = stepResultMapper.findByRunId(runId);
        return steps.stream()
                .filter(s -> s.getOutput() != null)
                .map(s -> {
                    Map<String, Object> req = new LinkedHashMap<>();
                    com.fasterxml.jackson.databind.JsonNode output = s.getOutput();

                    req.put("id", s.getId());
                    req.put("runId", s.getRunId());
                    req.put("method", getJsonText(output, "method", s.getType()));
                    req.put("url", getJsonText(output, "url", s.getDescription()));
                    req.put("statusCode", getJsonInt(output, "status_code",
                            getJsonInt(output, "statusCode", 0)));
                    req.put("responseTimeMs", s.getActualDurationMs());
                    req.put("assertionPassed", s.getTotalAssertions() > 0
                            && s.getAssertionsPassed() >= s.getTotalAssertions());
                    req.put("requestHeaders", getJsonNode(output, "request_headers"));
                    req.put("responseBody", getJsonText(output, "response_body", null));
                    req.put("createdAt", s.getCreatedAt());
                    return req;
                })
                .toList();
    }

    private String getJsonText(com.fasterxml.jackson.databind.JsonNode node, String field, String fallback) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            return node.get(field).asText();
        }
        return fallback;
    }

    private int getJsonInt(com.fasterxml.jackson.databind.JsonNode node, String field, int fallback) {
        if (node != null && node.has(field) && node.get(field).isNumber()) {
            return node.get(field).asInt();
        }
        return fallback;
    }

    private Object getJsonNode(com.fasterxml.jackson.databind.JsonNode node, String field) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            return node.get(field);
        }
        return null;
    }

    /**
     * 获取工件
     */
    public List<Artifact> getArtifacts(String runId) {
        return artifactMapper.findByRunId(runId);
    }

    /**
     * 获取 Flaky 测试列表
     * 前端期望: [{case_id, case_name, failure_rate, failure_count, last_failure_time}]
     */
    public List<Map<String, Object>> getFlakyList(int days, int limit) {
        List<Run> runs = getAllRuns();
        LocalDateTime startTime = LocalDateTime.now().minusDays(days);

        // 按 testcaseId 分组
        Map<String, List<Run>> grouped = runs.stream()
                .filter(r -> r.getCreatedAt() != null && r.getCreatedAt().isAfter(startTime))
                .filter(r -> r.getTestcaseId() != null)
                .collect(java.util.stream.Collectors.groupingBy(Run::getTestcaseId));

        return grouped.entrySet().stream()
                .map(entry -> {
                    String caseId = entry.getKey();
                    List<Run> caseRuns = entry.getValue();
                    long failCount = caseRuns.stream()
                            .filter(r -> Run.RunResult.FAIL.equals(r.getResult()))
                            .count();
                    if (failCount == 0) return null;
                    double failRate = (failCount * 100.0) / caseRuns.size();
                    LocalDateTime lastFailure = caseRuns.stream()
                            .filter(r -> Run.RunResult.FAIL.equals(r.getResult()))
                            .map(Run::getCreatedAt)
                            .max(LocalDateTime::compareTo)
                            .orElse(null);

                    Map<String, Object> item = new HashMap<>();
                    item.put("case_id", caseId);
                    item.put("case_name", caseId);  // 暂用 ID 作为名称
                    item.put("failure_rate", Math.round(failRate * 10.0) / 10.0);
                    item.put("failure_count", failCount);
                    item.put("last_failure_time", lastFailure != null ? lastFailure.toString() : null);
                    return item;
                })
                .filter(Objects::nonNull)
                .sorted((a, b) -> Long.compare((long) b.get("failure_count"), (long) a.get("failure_count")))
                .limit(limit)
                .toList();
    }

    /**
     * 获取失败 Top 列表
     * 前端期望: [{project_id, project_name, case_id, case_name, failure_count, last_failure_time}]
     */
    public List<Map<String, Object>> getFailedTop(int limit) {
        List<Run> runs = getAllRuns();

        // 按 testcaseId 分组统计失败次数
        Map<String, List<Run>> grouped = runs.stream()
                .filter(r -> Run.RunResult.FAIL.equals(r.getResult()))
                .filter(r -> r.getTestcaseId() != null)
                .collect(java.util.stream.Collectors.groupingBy(Run::getTestcaseId));

        return grouped.entrySet().stream()
                .map(entry -> {
                    String caseId = entry.getKey();
                    List<Run> caseRuns = entry.getValue();
                    Run latestRun = caseRuns.stream()
                            .max((a, b) -> {
                                if (a.getCreatedAt() == null) return -1;
                                if (b.getCreatedAt() == null) return 1;
                                return a.getCreatedAt().compareTo(b.getCreatedAt());
                            })
                            .orElse(caseRuns.get(0));

                    Map<String, Object> item = new HashMap<>();
                    item.put("project_id", latestRun.getProjectId());
                    item.put("project_name", latestRun.getProjectId());  // 暂用 ID 作为名称
                    item.put("case_id", caseId);
                    item.put("case_name", caseId);  // 暂用 ID 作为名称
                    item.put("failure_count", (long) caseRuns.size());
                    item.put("last_failure_time", latestRun.getCreatedAt() != null
                            ? latestRun.getCreatedAt().toString() : null);
                    return item;
                })
                .sorted((a, b) -> Long.compare((long) b.get("failure_count"), (long) a.get("failure_count")))
                .limit(limit)
                .toList();
    }
}