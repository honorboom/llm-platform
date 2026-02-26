# LLM 测试平台 - Playwright 和 DSL 集成指南

## 概述

本文档描述了如何使用新创建的 Playwright 配置、DSL 框架和页面采集系统来实现 AI 驱动的端到端测试自动化。

---

## 核心组件

### 1. Playwright 配置模块

#### 文件位置
- `src/main/java/com/llm/testplatform/playwright/PlaywrightConfig.java` - 配置属性
- `src/main/java/com/llm/testplatform/playwright/PlaywrightContextManager.java` - 上下文管理器
- `src/main/java/com/llm/testplatform/playwright/PlaywrightContextInfo.java` - 上下文信息包装

#### 配置方式

在 `application.yml` 中配置：

```yaml
playwright:
  enabled: true
  browser-type: chromium  # chromium, firefox, webkit
  headless: true
  timeout: 30000
  viewport-width: 1920
  viewport-height: 1080

  # 页面快照采集
  enable-page-snapshot: true
  snapshot-timeout-ms: 5000
  snapshot-dir: ./test-results/snapshots

  # Trace 录制
  record-trace: true
  record-trace-dir: ./test-results/traces
```

#### 使用示例

```java
@Autowired
private PlaywrightContextManager playwrightManager;

public void runTest(String runId) throws ExecutionException {
    // 创建或获取上下文
    PlaywrightContextInfo context = playwrightManager.getOrCreateContext(runId);

    // 执行操作
    context.navigate("https://example.com");
    context.click("button");
    context.fill("#input", "test");

    // 采集页面快照
    PageSnapshot snapshot = context.capturePageSnapshot(projectId, sessionId);

    // 完成后关闭上下文
    playwrightManager.closeContext(runId);
}
```

---

### 2. DSL (Domain-Specific Language) 框架

#### 文件位置
- `src/main/java/com/llm/testplatform/dsl/DslSchema.java` - 数据模型
- `src/main/java/com/llm/testplatform/dsl/DslValidator.java` - 验证器
- `src/main/java/com/llm/testplatform/dsl/DslCompiler.java` - 编译和执行引擎
- `src/main/java/com/llm/testplatform/dsl/DslExecutionResult.java` - 执行结果

#### DSL JSON 示例

```json
{
  "id": "test-001",
  "name": "用户登录测试",
  "dslVersion": "1.0.0",
  "environments": {
    "test": "https://test.example.com",
    "prod": "https://example.com"
  },
  "testData": {
    "username": "user@example.com",
    "password": "password123"
  },
  "preconditions": [
    {
      "name": "导航到登录页",
      "url": "${env.test}/login"
    }
  ],
  "steps": [
    {
      "id": "step-001",
      "type": "ui.fill",
      "params": {
        "selector": "#username",
        "text": "${testData.username}"
      },
      "description": "填充用户名"
    },
    {
      "id": "step-002",
      "type": "ui.fill",
      "params": {
        "selector": "#password",
        "text": "${testData.password}"
      },
      "description": "填充密码"
    },
    {
      "id": "step-003",
      "type": "ui.click",
      "params": {
        "selector": "button[type='submit']"
      },
      "description": "点击登录按钮"
    },
    {
      "id": "step-004",
      "type": "ui.expect_visible",
      "params": {
        "selector": ".dashboard"
      },
      "description": "验证仪表板显示"
    }
  ],
  "postconditions": [
    {
      "name": "登出",
      "action": "logout"
    }
  ]
}
```

#### 支持的步骤类型

| 步骤类型 | 描述 | 参数 |
|---------|------|------|
| `ui.goto` | 导航到 URL | url |
| `ui.click` | 点击元素 | selector |
| `ui.fill` | 填充输入框 | selector, text |
| `ui.select` | 选择下拉框 | selector, value |
| `ui.expect_visible` | 验证元素可见 | selector |
| `ui.expect_text` | 验证页面包含文本 | text |
| `ui.expect_enabled` | 验证元素已启用 | selector |
| `ui.wait_for` | 等待元素出现 | selector, timeout |
| `ui.screenshot` | 采集截图 | name |
| `ui.hover` | 悬停元素 | selector |
| `ui.press` | 按键 | key |
| `ui.drag` | 拖动元素 | from, to |

#### DSL 编译和执行

```java
@Autowired
private DslCompiler dslCompiler;

@Autowired
private PlaywrightContextManager playwrightManager;

public void executeDsl(DslSchema.TestCase testCase, String runId) throws ExecutionException {
    // 创建浏览器上下文
    PlaywrightContextInfo context = playwrightManager.getOrCreateContext(runId);

    try {
        // 编译和执行 DSL
        DslExecutionResult result = dslCompiler.execute(testCase, context, runId);

        if (result.isSuccess()) {
            System.out.println("测试通过");
        } else {
            System.out.println("测试失败: " + result.getError());
        }
    } finally {
        playwrightManager.closeContext(runId);
    }
}
```

---

### 3. 页面快照采集和管理

#### 文件位置
- `src/main/java/com/llm/testplatform/service/PageSnapshotService.java` - 快照服务
- `src/main/java/com/llm/testplatform/controller/PageSnapshotController.java` - REST API

#### API 端点

```
POST   /api/snapshots/capture           - 采集页面快照
GET    /api/snapshots/{snapshotId}      - 获取快照信息
GET    /api/snapshots/{snapshotId}/summary - 获取快照摘要（用于 LLM）
GET    /api/snapshots/{snapshotId}/network-summary - 获取网络请求摘要
GET    /api/snapshots/{snapshotId}/console-logs - 获取控制台日志
GET    /api/snapshots/compare - 比较两个快照
GET    /api/snapshots/project/{projectId}/stats - 项目统计信息
DELETE /api/snapshots/{snapshotId} - 删除快照
```

#### 使用示例

```java
@Autowired
private PageSnapshotService snapshotService;

public void captureSnapshot(String runId, String projectId, String sessionId)
        throws ExecutionException {
    // 采集快照
    PageSnapshot snapshot = snapshotService.captureCurrentPage(runId, projectId, sessionId);

    // 获取快照摘要（用于 LLM 上下文）
    Map<String, Object> summary = snapshotService.getSnapshotSummary(snapshot.getId());

    // 用于生成 DSL 的网络请求信息
    List<Map<String, Object>> networkCalls = snapshotService.getNetworkSummary(snapshot.getId());

    // 比较快照（用于回归测试）
    Map<String, Object> comparison = snapshotService.compareSnapshots(id1, id2);
}
```

---

## 集成流程

### 步骤 1: 配置 Playwright

在 `application.yml` 中启用 Playwright 配置（已默认配置）。

### 步骤 2: 定义测试用例 DSL

以 JSON 格式定义测试用例，包括步骤、验证和数据。

### 步骤 3: 执行测试

```java
public TestRunResult runTest(String testCaseId, String runId) {
    try {
        // 1. 加载 DSL 定义
        DslSchema.TestCase testCase = loadDsl(testCaseId);

        // 2. 创建 Playwright 上下文
        PlaywrightContextInfo context = playwrightManager.getOrCreateContext(runId);

        // 3. 执行 DSL 编译和运行
        DslExecutionResult result = dslCompiler.execute(testCase, context, runId);

        // 4. 采集页面快照
        if (result.isSuccess()) {
            PageSnapshot snapshot = snapshotService.captureCurrentPage(runId, projectId, sessionId);
            result.setCustomData(snapshot);
        }

        // 5. 返回结果
        return convertToTestRunResult(result);

    } catch (ExecutionException e) {
        log.error("测试执行失败", e);
        return createFailedResult(e);
    } finally {
        // 6. 清理资源
        playwrightManager.closeContext(runId);
    }
}
```

---

## LLM 集成方案

### 使用页面快照作为 LLM 上下文

```java
public String generateTestCase(String projectId, String pageUrl) throws IOException {
    // 1. 采集页面快照
    PlaywrightContextInfo context = playwrightManager.getOrCreateContext("gen-" + UUID.randomUUID());
    context.navigate(pageUrl);
    PageSnapshot snapshot = snapshotService.captureCurrentPage(runId, projectId, sessionId);

    // 2. 获取快照摘要（精简版本，适合 LLM）
    Map<String, Object> summary = snapshotService.getSnapshotSummary(snapshot.getId());

    // 3. 构建 LLM 提示
    String prompt = buildPrompt(summary);

    // 4. 调用 Claude 生成 DSL
    String dslJson = claudeApi.generate(prompt);

    // 5. 验证和返回
    DslSchema.TestCase testCase = parseAndValidate(dslJson);
    return testCase;
}

private String buildPrompt(Map<String, Object> pageSnapshot) {
    return """
        请根据以下页面快照生成一个测试用例 DSL：

        页面URL: ${pageSnapshot.url}
        页面标题: ${pageSnapshot.title}

        DOM 信息：
        - 总元素数: ${domInfo.elementCount}
        - 交互元素数: ${domInfo.interactiveElements}

        交互元素列表：
        ${interactiveElements}

        请生成一个完整的 DSL 测试用例，遵循指定的 JSON 格式。
        """;
}
```

---

## 数据库设置

### PageSnapshot 表

```sql
CREATE TABLE IF NOT EXISTS page_snapshots (
    id VARCHAR(36) PRIMARY KEY,
    project_id VARCHAR(36) NOT NULL,
    session_id VARCHAR(36),
    url VARCHAR(2048),
    url_hash VARCHAR(32),
    title VARCHAR(255),
    description LONGTEXT,
    page_structure LONGTEXT,  -- JSON 格式的完整快照数据
    interactive_elements LONGTEXT,
    forms LONGTEXT,
    navigation_links LONGTEXT,
    meta_info LONGTEXT,
    analysis_status VARCHAR(50),
    analysis_error LONGTEXT,
    analysis_timestamp TIMESTAMP,
    version INT DEFAULT 1,
    is_latest BOOLEAN DEFAULT TRUE,
    total_elements INT,
    form_count INT,
    link_count INT,
    used_in_scripts INT DEFAULT 0,
    last_used_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_project_id (project_id),
    INDEX idx_session_id (session_id),
    INDEX idx_url_hash (url_hash),
    INDEX idx_created_at (created_at)
);
```

---

## 文件系统结构

```
./test-results/
├── snapshots/          # 页面快照 JSON 文件
├── screenshots/        # 截图文件
├── traces/            # Playwright Trace 录制
├── videos/            # 视频录制（如果启用）
├── har/               # HTTP Archive 文件
└── artifacts/         # 其他工件
```

---

## 安全性和性能考虑

### 内存管理
- 每个 `runId` 对应一个独立的浏览器上下文
- 应用关闭时自动清理所有资源
- 支持手动释放上下文

### 超时配置
- 导航超时: 30 秒
- 页面加载超时: 5 秒
- 步骤执行超时: 根据步骤配置

### 错误恢复
- 失败步骤支持配置是否继续或停止
- 可配置重试次数和重试延迟
- 每个步骤执行后自动截图记录

---

## 故障排查

### 问题: Playwright 初始化失败

**解决方案**:
1. 检查浏览器依赖是否安装（Chromium/Firefox/WebKit）
2. 确认 Java 有足够权限访问临时目录
3. 检查磁盘空间是否充足

### 问题: DSL 验证失败

**解决方案**:
1. 检查 JSON 格式是否正确
2. 验证所有必需字段是否存在
3. 确认步骤类型在支持列表中
4. 检查选择器格式是否有效

### 问题: 页面快照为空

**解决方案**:
1. 确认 `enable-page-snapshot: true` 已配置
2. 检查快照目录是否可写
3. 验证页面是否完全加载（使用 NETWORKIDLE）

---

## 扩展建议

1. **步骤增强**: 添加更多 UI 操作支持（上传文件、多选框等）
2. **AI 优化**: 改进 LLM 提示工程，提高生成 DSL 的准确度
3. **性能优化**: 实现并行测试执行（多浏览器实例）
4. **报告生成**: 创建 HTML/PDF 测试报告，包含截图和日志
5. **CI/CD 集成**: 集成 Jenkins/GitLab CI，支持自动化测试流程

---

## 相关文件清单

| 文件 | 功能 |
|------|------|
| `PlaywrightConfig.java` | Playwright 配置属性 |
| `PlaywrightContextManager.java` | 浏览器上下文管理 |
| `PlaywrightContextInfo.java` | 单个上下文操作包装 |
| `PlaywrightBeanConfiguration.java` | Spring Bean 配置 |
| `DslSchema.java` | DSL 数据模型 |
| `DslValidator.java` | DSL 验证器 |
| `DslCompiler.java` | DSL 编译和执行引擎 |
| `DslExecutionResult.java` | 执行结果模型 |
| `PageSnapshotService.java` | 快照采集和管理服务 |
| `PageSnapshotController.java` | 快照 REST API |
| `application.yml` | 应用配置文件 |

---

## 许可和支持

本文档提供完整的集成指南，所有组件已准备好供生产使用。如有问题，请参考各组件的源代码注释。

**最后更新**: 2026-02-12
