package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.model.*;
import com.llm.testplatform.playwright.PlaywrightContextManager;
import com.llm.testplatform.playwright.PlaywrightContextInfo;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.RegisteredElement;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.LoadState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 页面分析服务 - 通过 Playwright 获取页面信息
 */
@Service
@Slf4j
@Transactional
public class PageAnalysisService {

    private final PageSnapshotMapper pageSnapshotMapper;
    private final ObjectMapper objectMapper;
    private final PlaywrightContextManager playwrightContextManager;
    private final LlmProvider llmProvider;
    private final ElementRegistry elementRegistry;

    @org.springframework.beans.factory.annotation.Value("${playwright.headless:true}")
    private boolean headless;

    @org.springframework.beans.factory.annotation.Value("${playwright.timeout:30000}")
    private int timeout;

    public PageAnalysisService(PageSnapshotMapper pageSnapshotMapper, ObjectMapper objectMapper,
                             PlaywrightContextManager playwrightContextManager,
                             LlmProvider llmProvider,
                             ElementRegistry elementRegistry) {
        this.pageSnapshotMapper = pageSnapshotMapper;
        this.objectMapper = objectMapper;
        this.playwrightContextManager = playwrightContextManager;
        this.llmProvider = llmProvider;
        this.elementRegistry = elementRegistry;
    }

    /**
     * 分析指定URL的页面
     * @param projectId 项目ID
     * @param url 页面URL
     * @param sessionId 可选的会话ID（用于关联对话）
     * @return 页面快照对象
     */
    public PageSnapshot analyzePage(String projectId, String url, String sessionId) throws Exception {
        return analyzePage(projectId, url, sessionId, false);
    }

    /**
     * 分析指定URL的页面（支持强制刷新）
     * @param projectId 项目ID
     * @param url 页面URL
     * @param sessionId 可选的会话ID（用于关联对话）
     * @param forceRefresh 是否强制重新分析（跳过缓存）
     * @return 页面快照对象
     */
    public PageSnapshot analyzePage(String projectId, String url, String sessionId, boolean forceRefresh) throws Exception {
        // 1. 检查URL是否已分析过（forceRefresh 时跳过缓存）
        String urlHash = calculateUrlHash(url);

        if (!forceRefresh) {
            Optional<PageSnapshot> existing = pageSnapshotMapper.findLatestByUrlHash(urlHash);
            if (existing.isPresent()) {
                log.info("页面已分析过，返回缓存: url={}", url);
                return existing.get();
            }
        } else {
            log.info("强制重新分析页面: url={}", url);
            // 将旧版本标记为非最新
            pageSnapshotMapper.markOthersAsOld(urlHash, "");
        }

        // 2. 使用 Playwright 导航并提取页面信息
        String runId = "page-analysis-" + System.currentTimeMillis();
        PlaywrightContextInfo ctx = null;
        List<InteractiveElement> elements;
        List<FormInfo> forms;
        List<NavigationLink> links;
        String pageTitle;
        PageSnapshot snapshot;

        try {
            // 创建或获取 Playwright 上下文
            ctx = playwrightContextManager.getOrCreateContext(runId);
            if (ctx == null) {
                throw new ExecutionException("无法创建 Playwright 上下文");
            }

            // 导航到页面
            log.debug("正在导航到页面: url={}", url);
            ctx.navigate(url);
            Thread.sleep(2000);

            // 3. 获取页面对象用于解析
            Page page = ctx.getPage();
            String pageContent = page.content();
            pageTitle = page.title();

            // 4. 提取页面结构、元素、表单等
            elements = extractInteractiveElements(page, pageContent);
            forms = extractFormInfo(page, pageContent);
            links = extractNavigationLinks(page, pageContent);
            PageMetaInfo metaInfo = extractMetaInfo(page, pageContent);

            // 5. 构建快照并立即保存到数据库（先保存，不等 LLM 分析）
            snapshot = buildPageSnapshot(
                projectId, sessionId, url, pageTitle,
                elements, forms, links, metaInfo
            );
            pageSnapshotMapper.insert(snapshot);
            log.info("页面快照已保存: projectId={}, url={}, snapshotId={}, elements={}",
                    projectId, url, snapshot.getId(), elements.size());

            // 6. 注册元素到 ElementRegistry（需要 page 对象，在关闭 Playwright 之前完成）
            int registeredCount = registerElementsToRegistry(page, snapshot.getId());
            log.info("元素注册到 ElementRegistry: snapshotId={}, registered={}",
                    snapshot.getId(), registeredCount);

        } catch (Exception e) {
            log.error("页面分析失败: url={}, error={}", url, e.getMessage(), e);
            throw new ExecutionException("页面分析失败: " + e.getMessage(), e);
        } finally {
            // 7. 关闭 Playwright 上下文（释放浏览器资源，后续 LLM 分析不需要浏览器）
            if (ctx != null) {
                try {
                    playwrightContextManager.closeContext(runId);
                    log.debug("关闭 Playwright 上下文: runId={}", runId);
                } catch (Exception e) {
                    log.warn("关闭 Playwright 上下文失败: runId={}", runId, e);
                }
            }
        }

        // 8. 调用 LLM 进行智能分析（不需要 Playwright，已提取的数据即可）
        try {
            String llmAnalysis = generateLlmAnalysis(url, pageTitle, elements, forms, links);
            if (llmAnalysis != null && !llmAnalysis.isEmpty()) {
                snapshot.setDescription(llmAnalysis);
                snapshot.setUpdatedAt(LocalDateTime.now());
                pageSnapshotMapper.update(snapshot);
                log.info("LLM 页面分析完成并更新: snapshotId={}", snapshot.getId());
            }
        } catch (Exception e) {
            log.warn("LLM 页面分析失败，快照已保存但无分析描述: url={}, error={}", url, e.getMessage());
        }

        return snapshot;
    }

    /**
     * 提取交互元素
     */
    private List<InteractiveElement> extractInteractiveElements(Page page, String pageContent) {
        List<InteractiveElement> elements = new ArrayList<>();
        int elementId = 1;

        try {
            // 提取所有 input 元素
            List<ElementHandle> inputs = page.querySelectorAll("input");
            for (ElementHandle input : inputs) {
                String type = input.getAttribute("type");
                String label = getElementLabel(input, page);
                String selector = generateOptimalSelector(input, "input");

                if (selector != null) {
                    InteractiveElement elem = InteractiveElement.builder()
                            .id("elem_" + elementId++)
                            .type(type != null ? type : "text")
                            .selector(selector)
                            .label(label)
                            .placeholder(input.getAttribute("placeholder"))
                            .visible(isElementVisible(input))
                            .required(input.getAttribute("required") != null)
                            .build();
                    elements.add(elem);
                }
                input.dispose();
            }

            // 提取所有 button 元素
            List<ElementHandle> buttons = page.querySelectorAll("button");
            for (ElementHandle button : buttons) {
                String selector = generateOptimalSelector(button, "button");
                if (selector != null) {
                    InteractiveElement elem = InteractiveElement.builder()
                            .id("elem_" + elementId++)
                            .type("button")
                            .selector(selector)
                            .label(button.innerText())
                            .visible(isElementVisible(button))
                            .build();
                    elements.add(elem);
                }
                button.dispose();
            }

            // 提取所有 select 元素
            List<ElementHandle> selects = page.querySelectorAll("select");
            for (ElementHandle select : selects) {
                String selector = generateOptimalSelector(select, "select");
                if (selector != null) {
                    InteractiveElement elem = InteractiveElement.builder()
                            .id("elem_" + elementId++)
                            .type("select")
                            .selector(selector)
                            .label(getElementLabel(select, page))
                            .visible(isElementVisible(select))
                            .required(select.getAttribute("required") != null)
                            .build();
                    elements.add(elem);
                }
                select.dispose();
            }

            // 提取所有 textarea 元素
            List<ElementHandle> textareas = page.querySelectorAll("textarea");
            for (ElementHandle textarea : textareas) {
                String selector = generateOptimalSelector(textarea, "textarea");
                if (selector != null) {
                    InteractiveElement elem = InteractiveElement.builder()
                            .id("elem_" + elementId++)
                            .type("textarea")
                            .selector(selector)
                            .label(getElementLabel(textarea, page))
                            .placeholder(textarea.getAttribute("placeholder"))
                            .visible(isElementVisible(textarea))
                            .required(textarea.getAttribute("required") != null)
                            .build();
                    elements.add(elem);
                }
                textarea.dispose();
            }

            // 提取所有 a 链接
            List<ElementHandle> links = page.querySelectorAll("a[href]");
            for (ElementHandle link : links) {
                String selector = generateOptimalSelector(link, "a");
                if (selector != null && isElementVisible(link)) {
                    InteractiveElement elem = InteractiveElement.builder()
                            .id("elem_" + elementId++)
                            .type("link")
                            .selector(selector)
                            .label(link.innerText())
                            .visible(true)
                            .build();
                    elements.add(elem);
                }
                link.dispose();
            }

        } catch (Exception e) {
            log.warn("提取交互元素失败", e);
        }

        return elements;
    }

    /**
     * 提取表单信息
     * 兼容原生 form 和 UI 框架表单（Element UI、Ant Design 等）
     */
    private List<FormInfo> extractFormInfo(Page page, String pageContent) {
        List<FormInfo> forms = new ArrayList<>();
        int formId = 1;

        try {
            // 兼容原生 form 和 UI 框架的表单容器
            List<ElementHandle> formElements = page.querySelectorAll(
                "form, .el-form, .ant-form, [role='form']"
            );
            Set<String> processedSelectors = new HashSet<>();

            for (ElementHandle form : formElements) {
                String formName = form.getAttribute("name");
                if (formName == null) {
                    formName = form.getAttribute("class");
                    if (formName != null && formName.length() > 30) {
                        formName = "form_" + formId;
                    }
                }
                if (formName == null) {
                    formName = "form_" + formId;
                }

                String selector = generateOptimalSelector(form, "form");
                if (selector != null && !processedSelectors.contains(selector)) {
                    processedSelectors.add(selector);

                    List<String> fieldIds = new ArrayList<>();
                    List<ElementHandle> inputs = form.querySelectorAll(
                        "input, textarea, select, .el-input input, .el-select input, .el-textarea textarea"
                    );
                    for (int i = 0; i < inputs.size(); i++) {
                        fieldIds.add("field_" + (formId) + "_" + (i + 1));
                        inputs.get(i).dispose();
                    }

                    // 只收录包含输入字段的表单容器
                    if (!fieldIds.isEmpty()) {
                        FormInfo formInfo = FormInfo.builder()
                                .id("form_" + formId++)
                                .name(formName)
                                .selector(selector)
                                .fieldIds(fieldIds)
                                .method(form.getAttribute("method"))
                                .action(form.getAttribute("action"))
                                .build();
                        forms.add(formInfo);
                    }
                }
                form.dispose();
            }
        } catch (Exception e) {
            log.warn("提取表单信息失败", e);
        }

        return forms;
    }

    /**
     * 提取导航链接
     * 兼容原生导航和 UI 框架菜单（Element UI、Ant Design 等）
     */
    private List<NavigationLink> extractNavigationLinks(Page page, String pageContent) {
        List<NavigationLink> links = new ArrayList<>();
        int linkId = 1;
        Set<String> processedHrefs = new HashSet<>();

        try {
            // 兼容各种导航/菜单结构
            List<ElementHandle> navLinks = page.querySelectorAll(
                "nav a, header a, aside a, " +
                ".navbar a, .menu a, .nav a, .sidebar a, " +
                ".el-menu a, .el-aside a, .el-header a, .el-menu-item a, " +
                ".ant-menu a, .ant-layout-sider a, .ant-layout-header a, " +
                "[role='navigation'] a, [role='menubar'] a, [role='menu'] a"
            );
            for (ElementHandle link : navLinks) {
                String href = link.getAttribute("href");
                String text = link.innerText();
                // 去重并过滤无效链接
                if (href != null && !href.isEmpty() && !href.equals("#") && !processedHrefs.contains(href)) {
                    processedHrefs.add(href);
                    String selector = generateOptimalSelector(link, "a");
                    if (selector != null) {
                        NavigationLink navLink = NavigationLink.builder()
                                .id("link_" + linkId++)
                                .text(text != null ? text.trim() : "")
                                .href(href)
                                .selector(selector)
                                .build();
                        links.add(navLink);
                    }
                }
                link.dispose();
            }

            // 如果以上选择器未找到链接，尝试提取所有可见的 <a> 链接作为兜底
            if (links.isEmpty()) {
                List<ElementHandle> allLinks = page.querySelectorAll("a[href]");
                for (ElementHandle link : allLinks) {
                    String href = link.getAttribute("href");
                    String text = link.innerText();
                    if (href != null && !href.isEmpty() && !href.equals("#")
                            && !processedHrefs.contains(href) && isElementVisible(link)) {
                        processedHrefs.add(href);
                        String selector = generateOptimalSelector(link, "a");
                        if (selector != null) {
                            NavigationLink navLink = NavigationLink.builder()
                                    .id("link_" + linkId++)
                                    .text(text != null ? text.trim() : "")
                                    .href(href)
                                    .selector(selector)
                                    .build();
                            links.add(navLink);
                        }
                    }
                    link.dispose();
                }
            }
        } catch (Exception e) {
            log.warn("提取导航链接失败", e);
        }

        return links;
    }

    /**
     * 提取页面元数据
     */
    private PageMetaInfo extractMetaInfo(Page page, String pageContent) {
        try {
            String language = page.locator("html").getAttribute("lang");
            if (language == null) {
                language = "en";
            }

            Map<String, Integer> viewport = new HashMap<>();
            viewport.put("width", 1920);
            viewport.put("height", 1080);

            return PageMetaInfo.builder()
                    .language(language)
                    .viewport(viewport)
                    .hasJavaScript(true)
                    .isResponsive(pageContent.contains("viewport"))
                    .build();
        } catch (Exception e) {
            log.warn("提取页面元数据失败", e);
            return PageMetaInfo.builder()
                    .language("en")
                    .hasJavaScript(true)
                    .build();
        }
    }

    /**
     * 调用 LLM 对页面结构进行智能分析
     * 基于统一 DSL 架构（Workflow + TestCase 两层语义）输出结构化分析
     */
    private String generateLlmAnalysis(String url, String title,
                                       List<InteractiveElement> elements,
                                       List<FormInfo> forms,
                                       List<NavigationLink> links) {
        try {
            String systemPrompt = "你是一个专业的 Web 页面分析专家和测试架构师。\n" +
                    "你需要基于以下架构原则分析页面：\n" +
                    "- 一套 DSL（单一来源），两层语义：Workflow DSL（描述多阶段测试流程）+ TestCase DSL（描述单用例步骤/断言/引用 element_id）\n" +
                    "- LLM 只产 DSL，不直接写代码；Runner 本地解释执行 DSL\n" +
                    "- 平台负责资产管理、权限控制、审计、结果聚合\n\n" +
                    "DSL 步骤类型参考：ui.goto, ui.click, ui.fill, ui.select, ui.hover, ui.press, " +
                    "ui.expect_visible, ui.expect_text, ui.wait_for, net.expect_request, api.request\n" +
                    "选择器优先级：data-testid > id > name > css > text_exact > text\n\n" +
                    "请用中文输出 Markdown 格式的分析报告。";

            StringBuilder userMessage = new StringBuilder();
            userMessage.append("请分析以下页面，识别可测试的业务流程和交互元素，输出 DSL 友好的结构化分析：\n\n");

            userMessage.append("## 页面信息\n");
            userMessage.append("- **URL**: ").append(url).append("\n");
            userMessage.append("- **标题**: ").append(title != null ? title : "无标题").append("\n\n");

            userMessage.append("## 交互元素 (共 ").append(elements.size()).append(" 个)\n");
            for (InteractiveElement elem : elements) {
                userMessage.append("- [").append(elem.getType()).append("] ")
                        .append(elem.getLabel() != null ? elem.getLabel() : "无标签")
                        .append(" | 选择器: `").append(elem.getSelector()).append("`")
                        .append(elem.getRequired() != null && elem.getRequired() ? " (必填)" : "")
                        .append("\n");
            }

            userMessage.append("\n## 表单 (共 ").append(forms.size()).append(" 个)\n");
            for (FormInfo form : forms) {
                userMessage.append("- ").append(form.getName())
                        .append(" | 方法: ").append(form.getMethod() != null ? form.getMethod() : "未知")
                        .append(" | 字段数: ").append(form.getFieldIds() != null ? form.getFieldIds().size() : 0)
                        .append("\n");
            }

            userMessage.append("\n## 导航链接 (共 ").append(links.size()).append(" 个)\n");
            for (NavigationLink link : links) {
                userMessage.append("- ").append(link.getText())
                        .append(" → ").append(link.getHref())
                        .append("\n");
            }

            userMessage.append("\n请从以下维度进行分析：\n\n");
            userMessage.append("### 1. 页面功能概述\n");
            userMessage.append("- 页面的核心业务功能和用途\n");
            userMessage.append("- 用户角色和关键 UI 元素\n\n");

            userMessage.append("### 2. Workflow 流程识别（多阶段测试）\n");
            userMessage.append("- 识别跨页面/多阶段的业务流程（适合 Workflow DSL）\n");
            userMessage.append("- 每个流程的 stage 划分和执行顺序\n");
            userMessage.append("- stage 间的数据依赖和变量传递（如登录后的 token、创建后的 ID）\n\n");

            userMessage.append("### 3. TestCase 场景识别（单用例测试）\n");
            userMessage.append("- 单页面内的测试用例（适合 TestCase DSL）\n");
            userMessage.append("- 每个场景需要的 step 类型（ui.goto/ui.fill/ui.click/ui.expect_* 等）\n");
            userMessage.append("- 正向和反向测试场景\n");
            userMessage.append("- 建议的断言策略（ui.expect_visible/ui.expect_text）\n\n");

            userMessage.append("### 4. 元素与 DSL 映射\n");
            userMessage.append("- 关键表单字段 → 对应的 ui.fill 步骤和选择器\n");
            userMessage.append("- 关键按钮/链接 → 对应的 ui.click 步骤\n\n");

            userMessage.append("### 5. 测试数据建议\n");
            userMessage.append("- 正向/反向测试数据\n");
            userMessage.append("- 边界值和特���字符\n");
            userMessage.append("- 敏感数据使用 {{key}} 模板变量引用\n\n");

            userMessage.append("### 6. 生成测试用例 DSL\n");
            userMessage.append("基于以上分析，为最核心的测试场景生成一个可直接执行的 TestCase DSL JSON。\n");
            userMessage.append("DSL 必须严格遵循以下格式，放在 ```json 代码块中：\n\n");
            userMessage.append("```json\n");
            userMessage.append("{\n");
            userMessage.append("  \"schema_version\": \"2.0\",\n");
            userMessage.append("  \"kind\": \"TestCase\",\n");
            userMessage.append("  \"metadata\": {\n");
            userMessage.append("    \"name\": \"用例名称\",\n");
            userMessage.append("    \"tags\": [\"标签1\", \"标签2\"]\n");
            userMessage.append("  },\n");
            userMessage.append("  \"testcase\": {\n");
            userMessage.append("    \"name\": \"用例名称\",\n");
            userMessage.append("    \"description\": \"用例描述\",\n");
            userMessage.append("    \"config\": {\n");
            userMessage.append("      \"base_url\": \"").append(url).append("\",\n");
            userMessage.append("      \"timeout_ms\": 30000\n");
            userMessage.append("    },\n");
            userMessage.append("    \"steps\": [\n");
            userMessage.append("      {\n");
            userMessage.append("        \"action\": \"navigate\",\n");
            userMessage.append("        \"target\": { \"url\": \"页面URL\" },\n");
            userMessage.append("        \"description\": \"步骤描述\"\n");
            userMessage.append("      },\n");
            userMessage.append("      {\n");
            userMessage.append("        \"action\": \"fill|click|select|hover|press|wait|screenshot\",\n");
            userMessage.append("        \"target\": { \"element_ref\": \"元素ID\", \"selector\": \"选择器\" },\n");
            userMessage.append("        \"value\": \"输入值（fill/select时需要）\",\n");
            userMessage.append("        \"description\": \"步骤描述\"\n");
            userMessage.append("      }\n");
            userMessage.append("    ],\n");
            userMessage.append("    \"assertions\": [\n");
            userMessage.append("      {\n");
            userMessage.append("        \"type\": \"url_contains|element_visible|element_text|element_count\",\n");
            userMessage.append("        \"target\": { \"element_ref\": \"元素ID\" },\n");
            userMessage.append("        \"expected\": \"预期值\",\n");
            userMessage.append("        \"description\": \"断言描述\"\n");
            userMessage.append("      }\n");
            userMessage.append("    ]\n");
            userMessage.append("  }\n");
            userMessage.append("}\n");
            userMessage.append("```\n\n");
            userMessage.append("注意：steps 中的 target.element_ref 应引用上方交互元素列表中的 ID，target.selector 使用对应的选择器。\n");
            userMessage.append("请根据页面实际元素生成至少一个完整的核心业务流程测试用例 DSL。\n");

            String analysis = llmProvider.chatWithLlm(systemPrompt, userMessage.toString());
            log.info("LLM 页面分析完成: url={}", url);
            return analysis;

        } catch (Exception e) {
            log.warn("LLM 页面分析失败，跳过: url={}, error={}", url, e.getMessage());
            return "";
        }
    }

    /**
     * 构建 PageSnapshot 对象
     */
    private PageSnapshot buildPageSnapshot(String projectId, String sessionId, String url, String title,
                                          List<InteractiveElement> elements, List<FormInfo> forms,
                                          List<NavigationLink> links, PageMetaInfo metaInfo) throws Exception {
        String id = UUID.randomUUID().toString();
        String urlHash = calculateUrlHash(url);

        Map<String, Object> elementsMap = new HashMap<>();
        elementsMap.put("elements", elements);

        Map<String, Object> formsMap = new HashMap<>();
        formsMap.put("forms", forms);

        Map<String, Object> linksMap = new HashMap<>();
        linksMap.put("links", links);

        return PageSnapshot.builder()
                .id(id)
                .projectId(projectId)
                .sessionId(sessionId)
                .url(url)
                .urlHash(urlHash)
                .title(title != null ? title : "Untitled")
                .pageStructure("{}")  // 简化版本，可后续扩展
                .interactiveElements(objectMapper.writeValueAsString(elementsMap))
                .forms(objectMapper.writeValueAsString(formsMap))
                .navigationLinks(objectMapper.writeValueAsString(linksMap))
                .metaInfo(objectMapper.writeValueAsString(metaInfo))
                .analysisStatus("SUCCESS")
                .analysisTimestamp(LocalDateTime.now())
                .version(1)
                .isLatest(true)
                .totalElements(elements.size())
                .formCount(forms.size())
                .linkCount(links.size())
                .usedInScripts(0)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    /**
     * 将页面交互元素注册到 ElementRegistry
     * 重新查询页面元素（避免修改 extractInteractiveElements 的 dispose 逻辑），
     * 调用 ElementRegistry.register() 为每个元素生成 LocatorChain 并持久化。
     */
    private int registerElementsToRegistry(Page page, String snapshotId) {
        int count = 0;
        String[] selectors = {"input", "button", "select", "textarea", "a[href]"};

        // 先清除旧数据（如果是重新分析）
        try {
            elementRegistry.deleteBySnapshotId(snapshotId);
        } catch (Exception e) {
            log.debug("清除旧元素注册记录: snapshotId={}", snapshotId);
        }

        for (String cssSelector : selectors) {
            try {
                List<ElementHandle> handles = page.querySelectorAll(cssSelector);
                String tag = cssSelector.contains("[") ? cssSelector.substring(0, cssSelector.indexOf('[')) : cssSelector;

                for (ElementHandle handle : handles) {
                    try {
                        RegisteredElement registered = elementRegistry.register(snapshotId, handle, tag, page);
                        if (registered != null) {
                            count++;
                        }
                    } catch (Exception e) {
                        log.debug("注册单个元素失败: tag={}, error={}", tag, e.getMessage());
                    } finally {
                        handle.dispose();
                    }
                }
            } catch (Exception e) {
                log.warn("注册元素类型失败: selector={}, error={}", cssSelector, e.getMessage());
            }
        }

        return count;
    }

    /**
     * 生成最优的选择器
     */
    private String generateOptimalSelector(ElementHandle element, String elementType) {
        try {
            // 优先级 1: data-testid
            String testId = element.getAttribute("data-testid");
            if (testId != null && !testId.isEmpty()) {
                return "data-testid=" + testId;
            }

            // 优先级 2: id
            String id = element.getAttribute("id");
            if (id != null && !id.isEmpty()) {
                return "id=" + id;
            }

            // 优先级 3: name（用于表单字段）
            String name = element.getAttribute("name");
            if (name != null && !name.isEmpty() && (elementType.equals("input") || elementType.equals("select") || elementType.equals("textarea"))) {
                return "name=" + name;
            }

            // 优先级 4: text（用于按钮、链接）
            if (elementType.equals("button") || elementType.equals("a")) {
                String text = element.innerText();
                if (text != null && !text.isEmpty() && text.length() < 50) {
                    return "text=" + text.trim();
                }
            }

            // 优先级 5: CSS 选择器（最后手段，但不使用生成，因为容易失效）
            return null;
        } catch (Exception e) {
            log.debug("生成选择器失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 获取元素的标签
     */
    private String getElementLabel(ElementHandle element, Page page) {
        try {
            String elementId = element.getAttribute("id");
            if (elementId != null && !elementId.isEmpty()) {
                ElementHandle label = page.querySelector("label[for='" + elementId + "']");
                if (label != null) {
                    String text = label.innerText();
                    label.dispose();
                    return text;
                }
            }

            String placeholder = element.getAttribute("placeholder");
            if (placeholder != null && !placeholder.isEmpty()) {
                return placeholder;
            }

            String ariaLabel = element.getAttribute("aria-label");
            if (ariaLabel != null && !ariaLabel.isEmpty()) {
                return ariaLabel;
            }

            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 检查元素是否可见
     */
    private boolean isElementVisible(ElementHandle element) {
        try {
            return element.isVisible();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 计算 URL 的 SHA256 哈希值
     */
    private String calculateUrlHash(String url) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            // 如果哈希失败，使用 URL 的 hashCode
            return String.valueOf(url.hashCode());
        }
    }

    /**
     * 获取最新的页面快照（通过URL）
     */
    public Optional<PageSnapshot> findLatestByUrl(String url) {
        String urlHash = calculateUrlHash(url);
        return pageSnapshotMapper.findLatestByUrlHash(urlHash);
    }

    /**
     * 获取项目的所有页面快照
     */
    public List<PageSnapshot> getSnapshotsByProjectId(String projectId) {
        return pageSnapshotMapper.findByProjectId(projectId);
    }

    /**
     * 获取会话关联的页面快照
     */
    public List<PageSnapshot> getSnapshotsBySessionId(String sessionId) {
        return pageSnapshotMapper.findBySessionId(sessionId);
    }
}
