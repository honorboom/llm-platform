package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.CreateProjectRequest;
import com.llm.testplatform.mapper.ProjectMapper;
import com.llm.testplatform.model.Project;
import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 项目服务
 */
@Service
@Slf4j
@Transactional
public class ProjectService {

    private final ProjectMapper projectMapper;
    private final ObjectMapper objectMapper;
    private final OkHttpClient httpClient;

    public ProjectService(ProjectMapper projectMapper, ObjectMapper objectMapper, OkHttpClient httpClient) {
        this.projectMapper = projectMapper;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    public Project createProject(CreateProjectRequest request) {
        LocalDateTime now = LocalDateTime.now();
        Project project = Project.builder()
                .id(UUID.randomUUID().toString())
                .name(request.getName())
                .baseUrl(request.getBaseUrl())
                .allowedDomains(request.getAllowedDomains())
                .environment(request.getEnvironment() != null ? request.getEnvironment() : "test")
                .description(request.getDescription())
                .createdAt(now)
                .updatedAt(now)
                .build();

        // 根据 baseUrl 和 allowedDomains 生成 URLs，并保存到 urls 字段
        List<String> generatedUrls = generateUrlsFromProject(project);
        project.setUrls(generatedUrls);

        projectMapper.insert(project);
        log.info("项目已创建: projectId={}, name={}, environment={}, urls={}",
                project.getId(), project.getName(), project.getEnvironment(), generatedUrls.size());
        return project;
    }

    public Optional<Project> getProjectById(String id) {
        Optional<Project> projectOpt = projectMapper.findById(id);
        return projectOpt.map(this::normalizeProject);
    }

    public List<Project> getAllProjects() {
        return projectMapper.findAll().stream()
                .map(this::normalizeProject)
                .collect(Collectors.toList());
    }

    /**
     * 规范化项目数据：将逗号分隔的 allowedDomains 字符串转换为数组
     */
    private Project normalizeProject(Project project) {
        if (project.getAllowedDomains() != null) {
            // 如果 allowedDomains 是 List 类型，保持不变
            // 如果是字符串（旧数据格式），需要转换
            Object domainsObj = project.getAllowedDomains();
            if (domainsObj instanceof String) {
                String domainsStr = (String) domainsObj;
                // 将逗号分隔的字符串转换为 List
                List<String> domainsList = Arrays.stream(domainsStr.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toList());
                project.setAllowedDomains(domainsList);
            }
        }
        return project;
    }

    public Project updateProject(String id, CreateProjectRequest request) {
        Optional<Project> existingOpt = projectMapper.findById(id);
        if (existingOpt.isEmpty()) {
            throw new RuntimeException("项目不存在: " + id);
        }

        Project existing = existingOpt.get();
        existing.setName(request.getName());
        existing.setBaseUrl(request.getBaseUrl());
        existing.setAllowedDomains(request.getAllowedDomains());
        if (request.getEnvironment() != null) {
            existing.setEnvironment(request.getEnvironment());
        }
        if (request.getDescription() != null) {
            existing.setDescription(request.getDescription());
        }
        existing.setUpdatedAt(LocalDateTime.now());

        // 根据更新后的 baseUrl 和 allowedDomains 重新生成 URLs
        List<String> generatedUrls = generateUrlsFromProject(existing);
        existing.setUrls(generatedUrls);

        projectMapper.update(existing);
        log.info("项目已更新: projectId={}, name={}, urls={}", id, request.getName(), generatedUrls.size());
        return existing;
    }

    public void deleteProject(String id) {
        projectMapper.deleteById(id);
        log.info("项目已删除: projectId={}", id);
    }

    public void testConnectivity(String id) {
        Optional<Project> projectOpt = projectMapper.findById(id);
        if (projectOpt.isEmpty()) {
            throw new RuntimeException("项目不存在: " + id);
        }

        Project project = projectOpt.get();
        try {
            Request request = new Request.Builder()
                    .url(project.getBaseUrl())
                    .head()
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                int code = response.code();
                // 接受 2xx 和 3xx 状态码为成功，4xx 状态码表示服务器存在但需要认证/权限
                if (code >= 500) {
                    throw new RuntimeException("服务器错误: HTTP " + code);
                }
                // 2xx, 3xx, 4xx 都认为是连接成功（服务器可访问）
            }
            log.info("项目连接测试成功: projectId={}, baseUrl={}", id, project.getBaseUrl());
        } catch (Exception e) {
            log.error("项目连接测试失败: projectId={}, baseUrl={}, error={}", id, project.getBaseUrl(), e.getMessage());
            throw new RuntimeException("连接测试失败: " + e.getMessage());
        }
    }

    /**
     * 生成项目的完整 URL 列表
     * 根据 base_url 和 allowed_domains 动态拼接
     */
    public List<String> generateProjectUrls(String projectId) {
        Optional<Project> projectOpt = projectMapper.findById(projectId);
        if (projectOpt.isEmpty()) {
            throw new RuntimeException("项目不存在: " + projectId);
        }

        Project project = projectOpt.get();

        // 如果已经配置了 urls，直接返回
        if (project.getUrls() != null && !project.getUrls().isEmpty()) {
            log.info("返回已配置的URLs: projectId={}, count={}", projectId, project.getUrls().size());
            return project.getUrls();
        }

        // 根据 baseUrl 和 allowedDomains 生成 URLs
        List<String> generatedUrls = generateUrlsFromProject(project);
        log.info("生成的URLs: projectId={}, count={}, urls={}", projectId, generatedUrls.size(), generatedUrls);
        return generatedUrls;
    }

    /**
     * 根据项目的 baseUrl 和 allowedDomains 生成完整的 URL 列表
     */
    private List<String> generateUrlsFromProject(Project project) {
        List<String> generatedUrls = new java.util.ArrayList<>();

        String baseUrl = project.getBaseUrl();
        if (baseUrl != null && !baseUrl.isEmpty()) {
            // 添加基础 URL
            generatedUrls.add(baseUrl);

            // 从 allowedDomains 生成更多 URLs
            List<String> allowedDomains = project.getAllowedDomains();
            if (allowedDomains != null && !allowedDomains.isEmpty()) {
                for (String domain : allowedDomains) {
                    if (domain != null && !domain.isEmpty()) {
                        // 确保 domain 不包含协议
                        String cleanDomain = domain.replaceAll("^(https?://)?", "");

                        // 从 baseUrl 提取协议
                        String protocol = "https://"; // 默认使用 https
                        if (baseUrl.startsWith("http://")) {
                            protocol = "http://";
                        }

                        String fullUrl = protocol + cleanDomain;
                        if (!generatedUrls.contains(fullUrl)) {
                            generatedUrls.add(fullUrl);
                        }
                    }
                }
            }
        }

        return generatedUrls;
    }
}

