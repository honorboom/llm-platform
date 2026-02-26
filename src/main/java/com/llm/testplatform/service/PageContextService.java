package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.mapper.PageSnapshotRefMapper;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.model.PageSnapshotRef;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 页面上下文管理服务 - 在对话中管理和引用页面信息
 */
@Service
@Slf4j
@Transactional
public class PageContextService {

    private final PageSnapshotMapper pageSnapshotMapper;
    private final PageSnapshotRefMapper pageSnapshotRefMapper;
    private final ObjectMapper objectMapper;

    public PageContextService(PageSnapshotMapper pageSnapshotMapper,
                             PageSnapshotRefMapper pageSnapshotRefMapper,
                             ObjectMapper objectMapper) {
        this.pageSnapshotMapper = pageSnapshotMapper;
        this.pageSnapshotRefMapper = pageSnapshotRefMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 获取会话的页面上下文
     * 用于构建系统提示，告诉 AI 可用的页面信息
     */
    public Map<String, Object> getSessionPageContext(String sessionId) {
        List<PageSnapshot> snapshots = pageSnapshotMapper.findBySessionId(sessionId);

        Map<String, Object> context = new HashMap<>();
        context.put("pageCount", snapshots.size());
        context.put("pages", snapshots.stream().map(this::convertToContextPage).toList());

        return context;
    }

    /**
     * 将页面快照转换为对话上下文格式（给 AI 看）
     */
    private Map<String, Object> convertToContextPage(PageSnapshot snapshot) {
        Map<String, Object> page = new HashMap<>();
        page.put("snapshotId", snapshot.getId());
        page.put("url", snapshot.getUrl());
        page.put("title", snapshot.getTitle());

        // 元素列表（用于 AI 参考）
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> elementsData = objectMapper.readValue(snapshot.getInteractiveElements(), Map.class);
            page.put("elements", elementsData.get("elements"));
        } catch (Exception e) {
            log.warn("解析交互元素失败: snapshotId={}", snapshot.getId());
            page.put("elements", new ArrayList<>());
        }

        // 表单信息（用于 AI 参考）
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> formsData = objectMapper.readValue(snapshot.getForms(), Map.class);
            page.put("forms", formsData.get("forms"));
        } catch (Exception e) {
            log.warn("解析表单信息失败: snapshotId={}", snapshot.getId());
            page.put("forms", new ArrayList<>());
        }

        // 导航链接（用于 AI 参考）
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> linksData = objectMapper.readValue(snapshot.getNavigationLinks(), Map.class);
            page.put("links", linksData.get("links"));
        } catch (Exception e) {
            log.warn("解析导航链接失败: snapshotId={}", snapshot.getId());
            page.put("links", new ArrayList<>());
        }

        return page;
    }

    /**
     * 从页面快照ID获取特定元素的选择器
     * 用于DSL生成时的选择器替换
     */
    public String getElementSelector(String snapshotId, String elementId) {
        Optional<PageSnapshot> snapshotOpt = pageSnapshotMapper.findById(snapshotId);
        if (snapshotOpt.isEmpty()) {
            return null;
        }

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> elementsData = objectMapper.readValue(snapshotOpt.get().getInteractiveElements(), Map.class);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> elements = (List<Map<String, Object>>) elementsData.get("elements");

            return elements.stream()
                    .filter(e -> elementId.equals(e.get("id")))
                    .map(e -> (String) e.get("selector"))
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.warn("获取元素选择器失败: snapshotId={}, elementId={}", snapshotId, elementId);
            return null;
        }
    }

    /**
     * 记录页面快照的引用
     * 当生成的测试脚本中使用了某个页面快照的元素时调用
     */
    public void recordPageReference(String snapshotId, String chatMessageId,
                                    String runId, String testcaseId,
                                    List<String> usedElementIds) {
        try {
            PageSnapshotRef ref = PageSnapshotRef.builder()
                    .id(UUID.randomUUID().toString())
                    .snapshotId(snapshotId)
                    .chatMessageId(chatMessageId)
                    .runId(runId)
                    .testcaseId(testcaseId)
                    .refType(determineRefType(chatMessageId, runId, testcaseId))
                    .elementIds(usedElementIds != null ? objectMapper.writeValueAsString(usedElementIds) : null)
                    .createdAt(LocalDateTime.now())
                    .build();

            pageSnapshotRefMapper.insert(ref);

            // 更新快照的使用统计
            pageSnapshotMapper.incrementUsageCount(snapshotId, LocalDateTime.now());

            log.info("页面快照引用已记录: snapshotId={}, refType={}, elementCount={}",
                    snapshotId, ref.getRefType(),
                    usedElementIds != null ? usedElementIds.size() : 0);
        } catch (Exception e) {
            log.warn("记录页面快照引用失败: snapshotId={}", snapshotId, e);
        }
    }

    /**
     * 确定引用类型
     */
    private String determineRefType(String chatMessageId, String runId, String testcaseId) {
        if (chatMessageId != null) {
            return "message";
        }
        if (runId != null) {
            return "run";
        }
        if (testcaseId != null) {
            return "testcase";
        }
        return "unknown";
    }

    /**
     * 获取页面快照的所有引用
     */
    public List<PageSnapshotRef> getPageReferences(String snapshotId) {
        return pageSnapshotRefMapper.findBySnapshotId(snapshotId);
    }

    /**
     * 获取某条消息的页面快照引用
     */
    public List<PageSnapshotRef> getMessagePageReferences(String chatMessageId) {
        return pageSnapshotRefMapper.findByChatMessageId(chatMessageId);
    }

    /**
     * 获取某次运行的页面快照引用
     */
    public List<PageSnapshotRef> getRunPageReferences(String runId) {
        return pageSnapshotRefMapper.findByRunId(runId);
    }

    /**
     * 获取某个测试用例的页面快照引用
     */
    public List<PageSnapshotRef> getTestcasePageReferences(String testcaseId) {
        return pageSnapshotRefMapper.findByTestcaseId(testcaseId);
    }

    /**
     * 获取项目所有分析的页面上下文
     */
    public Map<String, Object> getProjectPageContext(String projectId) {
        List<PageSnapshot> snapshots = pageSnapshotMapper.findByProjectId(projectId);

        Map<String, Object> context = new HashMap<>();
        context.put("pageCount", snapshots.size());
        context.put("pages", snapshots.stream().map(this::convertToContextPage).toList());
        context.put("totalElements", snapshots.stream().mapToInt(p -> p.getTotalElements() != null ? p.getTotalElements() : 0).sum());

        return context;
    }

    /**
     * 将页面上下文转换为系统提示的格式
     */
    public String formatPageContextForPrompt(List<PageSnapshot> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return "";
        }

        StringBuilder prompt = new StringBuilder();
        prompt.append("\n## 已分析的页面信息\n\n");
        prompt.append("你已获得以下页面的详细信息。你可以直接使用这些选择器（selector）生成测试脚本，无需推测：\n\n");

        for (PageSnapshot snapshot : snapshots) {
            prompt.append("### 页面: ").append(snapshot.getTitle()).append("\n");
            prompt.append("URL: ").append(snapshot.getUrl()).append("\n");
            prompt.append("快照ID: ").append(snapshot.getId()).append("\n");

            // 列出可用元素
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> elementsData = objectMapper.readValue(snapshot.getInteractiveElements(), Map.class);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> elements = (List<Map<String, Object>>) elementsData.get("elements");

                if (elements != null && !elements.isEmpty()) {
                    prompt.append("\n**可用的表单字段和交互元素：**\n");
                    for (Map<String, Object> elem : elements) {
                        String label = (String) elem.get("label");
                        String selector = (String) elem.get("selector");
                        String type = (String) elem.get("type");
                        prompt.append("- ").append(label != null ? label : type).append(": `")
                                .append(selector).append("` (").append(type).append(")\n");
                    }
                }
            } catch (Exception e) {
                log.debug("格式化元素失败", e);
            }

            // 列出表单
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> formsData = objectMapper.readValue(snapshot.getForms(), Map.class);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> forms = (List<Map<String, Object>>) formsData.get("forms");

                if (forms != null && !forms.isEmpty()) {
                    prompt.append("\n**可用的表单：**\n");
                    for (Map<String, Object> form : forms) {
                        String name = (String) form.get("name");
                        String selector = (String) form.get("selector");
                        prompt.append("- ").append(name).append(": `").append(selector).append("`\n");
                    }
                }
            } catch (Exception e) {
                log.debug("格式化表单失败", e);
            }

            prompt.append("\n");
        }

        return prompt.toString();
    }
}
