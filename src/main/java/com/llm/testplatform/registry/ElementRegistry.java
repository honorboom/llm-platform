package com.llm.testplatform.registry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.mapper.ElementRegistryMapper;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 元素注册表服务
 *
 * 职责：
 * 1. 将 PageAnalysisService 提取的元素注册为带 locator chain 的条目
 * 2. DSL 中的 element_ref → 解析为实际 Playwright locator
 * 3. 运行时按 locator chain 优先级尝试定位，自动降级
 *
 * 注意：不使用 @Transactional，由调用方管理事务。
 * 这样当 register/delete 操作失败时，异常不会被 Spring 事务代理拦截，
 * 调用方可以安全地 catch 异常而不会导致外部事务被标记为 rollback-only。
 */
@Service
@Slf4j
public class ElementRegistry {

    private final ElementRegistryMapper elementRegistryMapper;
    private final ObjectMapper objectMapper;

    public ElementRegistry(ElementRegistryMapper elementRegistryMapper, ObjectMapper objectMapper) {
        this.elementRegistryMapper = elementRegistryMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 从 Playwright ElementHandle 注册一个元素，生成 locator chain
     *
     * @param snapshotId 关联的页面快照 ID
     * @param handle     Playwright 元素句柄
     * @param tag        HTML 标签（input, button, select, a, textarea）
     * @param page       Playwright 页面对象（用于查找 label）
     * @return 注册后的元素
     */
    public RegisteredElement register(String snapshotId, ElementHandle handle, String tag, Page page) {
        LocatorChain chain = buildLocatorChain(handle, tag, page);

        if (chain.isEmpty()) {
            log.warn("元素无法生成有效的 locator chain: snapshotId={}, tag={}", snapshotId, tag);
            return null;
        }

        // 生成 element_id：基于 snapshot + 自增序号
        int nextIndex = elementRegistryMapper.countBySnapshotId(snapshotId) + 1;
        String elementId = String.format("el-%03d", nextIndex);

        // 提取元素属性
        String role = safeGetAttribute(handle, "role");
        String label = extractLabel(handle, tag, page);
        if (label != null && label.length() > 250) {
            label = label.substring(0, 250);
        }
        String inputType = "input".equals(tag) ? safeGetAttribute(handle, "type") : null;
        boolean visible = safeIsVisible(handle);
        boolean required = safeGetAttribute(handle, "required") != null;

        RegisteredElement element = RegisteredElement.builder()
                .id(UUID.randomUUID().toString())
                .elementId(elementId)
                .snapshotId(snapshotId)
                .tag(tag)
                .role(role)
                .label(label)
                .inputType(inputType)
                .visible(visible)
                .required(required)
                .locatorChain(chain)
                .createdAt(LocalDateTime.now())
                .build();

        // 持久化
        try {
            String chainJson = objectMapper.writeValueAsString(chain);
            elementRegistryMapper.insert(element.getId(), element.getElementId(),
                    element.getSnapshotId(), element.getTag(), element.getRole(),
                    element.getLabel(), element.getInputType(), element.getVisible(),
                    element.getRequired(), element.getSemanticGroup(),
                    chainJson, element.getBoundingBox());
        } catch (Exception e) {
            log.error("元素注册失败: elementId={}, snapshotId={}, tag={}, label={}, error={}",
                    elementId, snapshotId, tag, label, e.getMessage(), e);
            throw new ExecutionException("元素注册失败: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
        }

        log.debug("元素注册成功: elementId={}, snapshotId={}, tag={}, primary={}",
                elementId, snapshotId, tag,
                chain.getPrimary() != null ? chain.getPrimary().getStrategy() : "none");

        return element;
    }

    /**
     * 运行时解析：element_ref + snapshot_ref → LocatorChain
     * UIExecutor 调用此方法获取实际 locator chain
     */
    public LocatorChain resolveLocatorChain(String elementId, String snapshotId) {
        RegisteredElement element = findElement(elementId, snapshotId);
        if (element == null) {
            throw new ExecutionException(
                    "元素未找到: elementId=" + elementId + ", snapshotId=" + snapshotId);
        }
        return element.getLocatorChain();
    }

    /**
     * 查找已注册的元素
     */
    public RegisteredElement findElement(String elementId, String snapshotId) {
        try {
            Map<String, Object> row = elementRegistryMapper.findByElementIdAndSnapshotId(elementId, snapshotId);
            if (row == null) return null;
            return mapToRegisteredElement(row);
        } catch (Exception e) {
            log.error("查找元素失败: elementId={}, snapshotId={}", elementId, snapshotId, e);
            return null;
        }
    }

    /**
     * 获取快照下的所有已注册元素
     */
    public List<RegisteredElement> findBySnapshotId(String snapshotId) {
        try {
            List<Map<String, Object>> rows = elementRegistryMapper.findAllBySnapshotId(snapshotId);
            return rows.stream().map(this::mapToRegisteredElement).filter(Objects::nonNull).toList();
        } catch (Exception e) {
            log.error("获取快照元素失败: snapshotId={}", snapshotId, e);
            return List.of();
        }
    }

    /**
     * 按关键词搜索元素（V1：简单字符串匹配）
     */
    public List<RegisteredElement> search(String snapshotId, String query, int limit) {
        List<RegisteredElement> all = findBySnapshotId(snapshotId);
        String q = query.toLowerCase();

        return all.stream()
                .filter(e -> matchesQuery(e, q))
                .sorted(Comparator.comparingDouble(e -> -calculateRelevance((RegisteredElement) e, q)))
                .limit(Math.min(limit, 10))
                .toList();
    }

    /**
     * 删除快照下的所有元素（重新分析时调用）
     */
    public void deleteBySnapshotId(String snapshotId) {
        elementRegistryMapper.deleteBySnapshotId(snapshotId);
        log.info("已清除快照元素: snapshotId={}", snapshotId);
    }

    // ═══════════════════════════════════════════════
    // 内部方法
    // ═══════════════════════════════════════════════

    /**
     * 构建 Locator Chain：按优先级提取多种定位策略
     */
    private LocatorChain buildLocatorChain(ElementHandle handle, String tag, Page page) {
        LocatorChain chain = new LocatorChain();

        // 优先级 1: data-testid（最稳定）
        String testId = safeGetAttribute(handle, "data-testid");
        if (testId != null && !testId.isEmpty()) {
            chain.add(LocatorChain.dataTestId(testId));
        }

        // 优先级 2: id 属性
        String id = safeGetAttribute(handle, "id");
        if (id != null && !id.isEmpty()) {
            chain.add(LocatorChain.id(id));
        }

        // 优先级 3: role + accessible name（aria-label）
        String role = safeGetAttribute(handle, "role");
        String ariaLabel = safeGetAttribute(handle, "aria-label");
        if (role != null && ariaLabel != null && !ariaLabel.isEmpty()) {
            chain.add(LocatorChain.roleAndName(role, ariaLabel));
        }

        // 优先级 4: label（通过 for 属性关联或 aria-label）
        String label = extractLabel(handle, tag, page);
        if (label != null && !label.isEmpty() && label.length() < 50) {
            chain.add(LocatorChain.label(label));
        }

        // 优先级 5: name 属性（表单字段）
        String name = safeGetAttribute(handle, "name");
        if (name != null && !name.isEmpty()) {
            chain.add(LocatorChain.nameAttr(name));
        }

        // 优先级 6: placeholder
        String placeholder = safeGetAttribute(handle, "placeholder");
        if (placeholder != null && !placeholder.isEmpty()) {
            chain.add(LocatorChain.placeholder(placeholder));
        }

        // 优先级 7: 文本内容（按钮、链接）
        if ("button".equals(tag) || "a".equals(tag)) {
            try {
                String text = handle.innerText();
                if (text != null && !text.isEmpty() && text.length() < 50) {
                    chain.add(LocatorChain.textExact(text.trim()));
                }
            } catch (Exception ignored) {}
        }

        return chain;
    }

    private String extractLabel(ElementHandle handle, String tag, Page page) {
        try {
            // 方式 1: 通过 for 属性关联的 label
            String elementId = safeGetAttribute(handle, "id");
            if (elementId != null && !elementId.isEmpty() && page != null) {
                ElementHandle labelElem = page.querySelector("label[for='" + elementId + "']");
                if (labelElem != null) {
                    String text = labelElem.innerText();
                    labelElem.dispose();
                    if (text != null && !text.trim().isEmpty()) return text.trim();
                }
            }

            // 方式 2: aria-label
            String ariaLabel = safeGetAttribute(handle, "aria-label");
            if (ariaLabel != null && !ariaLabel.isEmpty()) return ariaLabel;

            // 方式 3: placeholder
            String placeholder = safeGetAttribute(handle, "placeholder");
            if (placeholder != null && !placeholder.isEmpty()) return placeholder;

            // 方式 4: innerText（按钮、链接）
            if ("button".equals(tag) || "a".equals(tag)) {
                String text = handle.innerText();
                if (text != null && !text.trim().isEmpty() && text.length() < 100) return text.trim();
            }

            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private String safeGetAttribute(ElementHandle handle, String attr) {
        try {
            return handle.getAttribute(attr);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean safeIsVisible(ElementHandle handle) {
        try {
            return handle.isVisible();
        } catch (Exception e) {
            return false;
        }
    }

    private boolean matchesQuery(RegisteredElement e, String query) {
        if (e.getLabel() != null && e.getLabel().toLowerCase().contains(query)) return true;
        if (e.getTag() != null && e.getTag().toLowerCase().contains(query)) return true;
        if (e.getRole() != null && e.getRole().toLowerCase().contains(query)) return true;
        if (e.getInputType() != null && e.getInputType().toLowerCase().contains(query)) return true;
        if (e.getElementId() != null && e.getElementId().toLowerCase().contains(query)) return true;
        return false;
    }

    private double calculateRelevance(RegisteredElement e, String query) {
        double score = 0.0;
        if (e.getLabel() != null && e.getLabel().toLowerCase().equals(query)) score += 1.0;
        else if (e.getLabel() != null && e.getLabel().toLowerCase().contains(query)) score += 0.7;
        if (e.getTag() != null && e.getTag().toLowerCase().equals(query)) score += 0.3;
        if (e.getVisible() != null && e.getVisible()) score += 0.1;
        return score;
    }

    private RegisteredElement mapToRegisteredElement(Map<String, Object> row) {
        try {
            String chainJson = (String) row.get("locator_chain");
            LocatorChain chain = chainJson != null
                    ? objectMapper.readValue(chainJson, LocatorChain.class)
                    : new LocatorChain();

            return RegisteredElement.builder()
                    .id((String) row.get("id"))
                    .elementId((String) row.get("element_id"))
                    .snapshotId((String) row.get("snapshot_id"))
                    .tag((String) row.get("tag"))
                    .role((String) row.get("role"))
                    .label((String) row.get("label"))
                    .inputType((String) row.get("input_type"))
                    .visible(row.get("visible") != null && (Boolean) row.get("visible"))
                    .required(row.get("required") != null && (Boolean) row.get("required"))
                    .semanticGroup((String) row.get("semantic_group"))
                    .locatorChain(chain)
                    .boundingBox((String) row.get("bounding_box"))
                    .build();
        } catch (Exception e) {
            log.error("映射 RegisteredElement 失败", e);
            return null;
        }
    }
}
