package com.llm.testplatform.controller;

import com.llm.testplatform.dto.CreateProjectRequest;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.model.Project;
import com.llm.testplatform.service.ProjectService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 项目 API 控制器
 */
@RestController
@RequestMapping("/api/projects")
@Slf4j
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping
    public ResponseEntity<?> createProject(@RequestBody CreateProjectRequest request) {
        try {
            // 校验请求
            if (request.getName() == null || request.getName().isEmpty()) {
                throw new ValidationException("项目名称不能为空");
            }
            if (request.getBaseUrl() == null || request.getBaseUrl().isEmpty()) {
                throw new ValidationException("基础 URL 不能为空");
            }

            Project project = projectService.createProject(request);
            log.info("项目已创建: projectId={}, name={}", project.getId(), project.getName());
            return ResponseEntity.status(HttpStatus.CREATED).body(project);
        } catch (ValidationException e) {
            log.warn("创建项目验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("创建项目异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping
    public ResponseEntity<?> listProjects() {
        List<Project> projects = projectService.getAllProjects();
        return ResponseEntity.ok(projects);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProject(@PathVariable String id) {
        Optional<Project> project = projectService.getProjectById(id);
        if (project.isPresent()) {
            return ResponseEntity.ok(project.get());
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateProject(@PathVariable String id, @RequestBody CreateProjectRequest request) {
        try {
            Project project = projectService.updateProject(id, request);
            return ResponseEntity.ok(project);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteProject(@PathVariable String id) {
        try {
            projectService.deleteProject(id);
            return ResponseEntity.ok(Map.of("message", "项目已删除"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/test-connectivity")
    public ResponseEntity<?> testConnectivity(@PathVariable String id) {
        try {
            projectService.testConnectivity(id);
            return ResponseEntity.ok(Map.of("message", "连接测试成功"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取项目配置的所有URL
     * 如果已配置则返回配置的URLs，否则根据 base_url 和 allowed_domains 动态生成
     * GET /api/projects/{projectId}/urls
     */
    @GetMapping("/{projectId}/urls")
    public ResponseEntity<?> getProjectUrls(@PathVariable String projectId) {
        try {
            List<String> urls = projectService.generateProjectUrls(projectId);

            log.info("获取项目URLs: projectId={}, count={}", projectId, urls.size());
            return ResponseEntity.ok(Map.of(
                "projectId", projectId,
                "urls", urls,
                "count", urls.size()
            ));
        } catch (Exception e) {
            log.error("获取项目URLs失败: projectId={}, error={}", projectId, e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
