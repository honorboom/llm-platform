# LLM 测试平台 - P0 前端实现完成文档

## 📋 实现进度

### ✅ 已完成 (P0)

| 模块 | 页面 | 路由 | 状态 | 说明 |
|------|------|------|------|------|
| **仪表盘** | Dashboard | `/dashboard` | ✅ 完成 | 统计卡片、Flaky 指标、失败 Top5、Worker 状态 |
| **项目** | Projects List | `/projects` | ✅ 完成 | 项目列表、新建、编辑、删除、测试连接 |
| **项目** | Project Detail | `/projects/:id` | ✅ 完成 | Tabs: Settings、Auth、Data Factory |
| **测试资产** | TestCases List | `/test-assets/testcases` | ✅ 完成 | 用例列表、过滤、运行、复制、删除 |
| **测试资产** | TestCase Edit | `/test-assets/testcases/:id/edit` | ✅ 完成 | DSL 编辑、验证、格式化、保存 |
| **运行中心** | Runs List | `/runs` | ✅ 完成 | 运行列表、过滤、搜索、删除 |
| **运行中心** | Run Detail | `/runs/:id` | ✅ 完成 | Tabs: Summary、Steps、Network、Artifacts、Re-run |
| **系统** | Workers | `/system/workers` | ✅ 完成 | 队列统计、Worker 列表、失败运行管理 |
| **对话** | Chat | `/chat` | ⚠️ 需优化 | 会话管理、消息流、RunCard 嵌入 |

---

## 🏗️ 架构设计

### 前端目录结构

```
frontend/src/
├── pages/                  # 页面组件
│   ├── index.tsx          # 导出所有页面
│   ├── Dashboard.tsx      # 仪表盘页面
│   ├── Projects.tsx       # 项目列表 + 详情
│   ├── TestCases.tsx      # 测试用例列表 + 编辑
│   ├── Runs.tsx           # 运行列表 + 详情（核心）
│   ├── SystemWorkers.tsx  # 执行器与队列
│   └── Chat.tsx           # 对话页面（已有）
├── components/            # 可复用组件
│   ├── RunCard.tsx        # 运行卡片
│   ├── ChatArea.tsx       # 聊天区域
│   ├── MessageList.tsx    # 消息列表
│   ├── InputBox.tsx       # 输入框
│   └── SessionList.tsx    # 会话列表
├── layout/
│   └── Layout.tsx         # 应用布局（已更新）
├── api/
│   └── index.ts           # API 客户端（已扩展）
├── types/
│   └── index.ts           # TypeScript 类型（已扩展）
├── hooks/
│   ├── index.ts           # Hook 导出
│   └── useSessionManagement.ts # 会话管理 Hook
├── utils/
│   └── helpers.ts         # 工具函数（新增）
├── App.tsx                # 应用入口（已更新）
└── main.tsx               # React 启动
```

---

## 🔌 与 Java Playwright 集成

### 1. 后端 API 端点（需在 Java 后端实现）

#### Dashboard API
```java
// 获取运行统计
GET /api/runs/stats?range=today|week|month
Response: {
  "total": 100,
  "queued": 5,
  "running": 3,
  "done": 92,
  "error": 0
}

// 获取 Flaky 用例
GET /api/runs/flaky-list?days=7&limit=10
Response: [{
  "case_id": "uuid",
  "case_name": "登录烟雾测试",
  "failure_rate": 25.5,
  "failure_count": 5,
  "last_failure_time": "2024-01-15T10:30:00Z"
}]

// 获取失败 Top5
GET /api/runs/failed-top?limit=5
```

#### Projects API
```java
GET /api/projects                           // 获取项目列表
POST /api/projects                          // 创建项目
GET /api/projects/:id                       // 获取项目详情
PUT /api/projects/:id                       // 更新项目
DELETE /api/projects/:id                    // 删除项目
POST /api/projects/:id/test-connectivity    // 测试连接
```

#### TestCases API
```java
GET /api/testcases?projectId=...&tag=...    // 获取用例列表
POST /api/testcases                         // 创建用例
GET /api/testcases/:id                      // 获取用例详情
PUT /api/testcases/:id                      // 更新用例
DELETE /api/testcases/:id                   // 删除用例
POST /api/testcases/:id/duplicate           // 复制用例
POST /api/testcases/validate                // 验证 DSL
POST /api/testcases/:id/publish             // 发布版本
```

#### Runs API（核心，与 Playwright 紧密相关）
```java
// 获取运行列表
GET /api/runs?status=QUEUED|RUNNING|DONE&result=PASS|FAIL

// 创建运行（触发 Playwright 执行）
POST /api/runs
Body: {
  "testcaseId": "uuid",
  "projectId": "uuid",
  "intentText": "可选，用于 Chat 方式"
}
Response: {
  "id": "run_id",
  "status": "QUEUED",
  "created_at": "2024-01-15T10:30:00Z"
}

// 获取运行详情
GET /api/runs/:id

// 获取运行摘要
GET /api/runs/:id/summary
Response: {
  "pass_count": 8,
  "fail_count": 2,
  "total_steps": 10,
  "duration_ms": 15000,
  "budgets_used": {
    "steps_used": 10,
    "max_steps": 100,
    "time_used_sec": 15,
    "max_time_sec": 600,
    "api_calls_used": 5,
    "max_api_calls": 50
  }
}

// 获取步骤结果（Playwright 执行日志）
GET /api/runs/:id/steps
Response: [{
  "id": "step_id",
  "step_id": "step_1",
  "step_index": 1,
  "type": "ui_click|ui_input|api_request|assertion|wait",
  "status": "PASS|FAIL",
  "actual_duration_ms": 1000,
  "description": "Click login button",
  "error_message": "Element not found",
  "input": { "selector": "#login-btn", "action": "click" },
  "output": { "success": true }
}]

// 获取网络请求（Playwright 拦截）
GET /api/runs/:id/network
Response: [{
  "method": "GET|POST|PUT|DELETE",
  "url": "https://api.example.com/user",
  "status_code": 200,
  "response_time_ms": 150,
  "assertion_passed": true
}]

// 获取工件（Trace、截图等）
GET /api/runs/:id/artifacts
Response: [{
  "id": "artifact_id",
  "type": "TRACE|SCREENSHOT|API_DUMP|LOG",
  "file_name": "trace.zip",
  "file_path": "/data/artifacts/run_id/trace.zip",
  "file_size": 5242880,
  "step_id": "optional"
}]
```

#### System API
```java
GET /api/system/queue/stats                 // 获取队列统计
POST /api/system/queue/pause                // 暂停队列
POST /api/system/queue/resume               // 恢复队列
GET /api/system/workers                     // 获取 Worker 列表
```

---

### 2. 前端如何调用 Playwright

#### 方案 A：通过 DSL 执行
```typescript
// 用户在前端创建 DSL
const dsl = {
  meta: { name: "Login Test", version: "1.0" },
  steps: [
    {
      step_id: "step_1",
      type: "ui_navigate",
      target: "${baseUrl}/login",
      timeout: 10000
    },
    {
      step_id: "step_2",
      type: "ui_input",
      selector: "[data-testid='username']",
      text: "testuser"
    },
    {
      step_id: "step_3",
      type: "ui_click",
      selector: "[data-testid='login-btn']"
    },
    {
      step_id: "step_4",
      type: "api_request",
      method: "GET",
      url: "${baseUrl}/api/user"
    }
  ]
};

// 保存用例
await testCaseApi.create({
  projectId: "project_id",
  name: "Login Test",
  dslJson: JSON.stringify(dsl)
});

// 触发执行（调用后端 Playwright）
const result = await runApi.create({
  testcaseId: "testcase_id"
});

// 轮询获取结果
const run = await runApi.getById(result.data.id);
const steps = await runApi.getSteps(result.data.id);
const artifacts = await runApi.getArtifacts(result.data.id);
```

#### 方案 B：通过 Chat 生成 DSL
```typescript
// 用户输入自然语言意图
const intentText = "测试登录流程，账号为 test@example.com，密码为 123456";

// Chat 调用 LLM 生成 DSL
const response = await chatApi.generateDsl(intentText, projectId);
// LLM 返回结构化 DSL

// 前端直接执行或保存
await runApi.create({ testcaseId: response.testcaseId });
```

---

### 3. Java 后端 Playwright 实现要点

#### UIExecutor 执行流程
```java
@Service
public class UIExecutor implements Executor {

  private final PlaywrightManager playwrightManager;

  @Override
  public ExecutionResult execute(TestStep step, ExecutionContext ctx) {
    // 1. 初始化浏览器
    Browser browser = playwrightManager.createBrowser(ctx.getProject());
    Page page = browser.newPage();

    // 2. 记录网络请求和性能数据
    page.onRequest(request -> {
      logNetworkRequest(ctx.getRunId(), request);
    });
    page.onResponse(response -> {
      logNetworkResponse(ctx.getRunId(), response);
    });

    // 3. 执行步骤
    try {
      switch(step.getType()) {
        case "ui_navigate":
          page.navigate(step.getTarget(), new Page.NavigateOptions()
            .setTimeout(step.getTimeout()));
          break;
        case "ui_click":
          page.click(step.getSelector());
          break;
        case "ui_input":
          page.fill(step.getSelector(), step.getText());
          break;
      }
    } catch (Exception e) {
      return ExecutionResult.failure(e.getMessage());
    }

    // 4. 保存工件
    page.screenshot(new Page.ScreenshotOptions()
      .setPath(ctx.getArtifactPath() + "/screenshot.png"));

    // 5. 生成 Trace
    ctx.getTracing().stop(new Tracing.StopOptions()
      .setPath(ctx.getArtifactPath() + "/trace.zip"));

    return ExecutionResult.success();
  }
}
```

#### 工件存储结构
```
/data/artifacts/
├── run_id_1/
│   ├── trace.zip                 # Playwright Trace（可用 Inspector 打开）
│   ├── screenshots/
│   │   ├── step_1.png
│   │   ├── step_2.png
│   │   └── step_3.png
│   ├── api_dump.jsonl            # 网络请求日志（JSONL 格式）
│   └── run.log                   # 执行日志
└── run_id_2/
    └── ...
```

---

## 🚀 启动和开发

### 前端开发

```bash
cd frontend

# 安装依赖
npm install

# 开发模式（hot reload）
npm run dev
# 访问 http://localhost:5173

# 构建生产版本
npm run build

# 类型检查
npm run type-check
```

### 与后端集成

```bash
# 后端启动（确保在 8081 端口）
cd ..
docker-compose up -d postgres redis
mvn clean package
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar

# 前端配置（frontend/vite.config.ts）
export default defineConfig({
  server: {
    proxy: {
      '/api': {
        target: 'http://localhost:8081',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, '/api')
      }
    }
  }
})
```

---

## 📱 关键页面功能清单

### Dashboard
- [x] 运行统计卡片（今日/本周/本月）
- [x] 结果统计（通过率、通过数、失败数）
- [x] Flaky 指标表格（可点击跳转）
- [x] 失败 Top5 排行
- [x] 队列和 Worker 状态
- [ ] 自动刷新（可选）

### Projects
- [x] 项目列表（支持分页、排序）
- [x] 新增/编辑/删除项目
- [x] 测试连通性
- [x] Settings Tab（预算配置）
- [ ] Auth Tab（认证策略）
- [ ] Data Factory Tab（测试数据）
- [ ] 批量导出（P2）

### TestCases
- [x] 用例列表（支持过滤、搜索）
- [x] 用例编辑（DSL 编辑器）
- [x] DSL 验证和格式化
- [x] 运行用例
- [x] 复制用例
- [x] 删除用例
- [ ] 版本历史（P2）

### Runs（核心）
- [x] 运行列表（多维度过滤）
- [x] Summary Tab（结果、步骤、预算、失败原因）
- [x] Steps Tab（步骤日志、展开详情、失败过滤）
- [x] Network Tab（请求列表、响应体预览、脱敏）
- [x] Artifacts Tab（截图、Trace、日志、下载）
- [x] Re-run Tab（重新执行选项）

### Chat
- [x] 会话管理（新建、删除、重命名）
- [x] 消息流展示（用户/助手）
- [x] RunCard 嵌入展示
- [ ] 自然语言生成 DSL（依赖后端 LLM）
- [ ] 实时状态轮询

### System/Workers
- [x] 队列统计（长度、速率、状态）
- [x] Worker 列表（状态、并发、心跳）
- [x] 暂停/恢复队列
- [x] 失败运行列表
- [ ] 重试失败运行（后端实现后）

---

## 🔗 数据流示意图

```
用户在前端 Chat 输入意图
  ↓
Chat 调用 LLM API 生成 DSL
  ↓
前端验证 DSL（JSON Schema）
  ↓
POST /api/runs（创建运行）
  ↓
后端入队（Redisson RQueue）
  ↓
Worker 消费队列
  ↓
Playwright 执行（browser.goto、click、fill 等）
  ↓
记录步骤结果、网络请求、截图、Trace
  ↓
保存工件到 /data/artifacts/
  ↓
前端轮询获取 Run 状态
  ↓
Run 完成后展示 Summary、Steps、Network、Artifacts
```

---

## 🛠️ 常见问题和解决方案

### Q1: 如何处理 Playwright 网络拦截？
**A**: 在 Java 后端 UIExecutor 中：
```java
page.route("**/*", route -> {
  Request request = route.request();
  Response response = route.fetch();

  // 记录网络请求和响应
  NetworkRequest networkRequest = new NetworkRequest();
  networkRequest.setMethod(request.method());
  networkRequest.setUrl(request.url());
  networkRequest.setRequestHeaders(request.headers());
  networkRequest.setResponseStatus(response.status());
  networkRequest.setResponseBody(response.text());

  saveNetworkRequest(runId, networkRequest);
  route.resume();
});
```

### Q2: 如何生成高质量的 Trace？
**A**: 在浏览器启动时开启 Trace：
```java
BrowserContext ctx = browser.newContext();
ctx.tracing().start(new Tracing.StartOptions()
  .setScreenshots(true)
  .setSnapshots(true));

// 执行步骤...

ctx.tracing().stop(new Tracing.StopOptions()
  .setPath("/data/artifacts/run_id/trace.zip"));
```

### Q3: 前端如何处理大型 Artifacts？
**A**:
- 截图：按需加载（点击预览）
- Trace：提供下载链接（用 Playwright Inspector 打开）
- 日志：分页显示或搜索功能
- API Dump：流式预览，脱敏敏感信息

---

## 📊 性能优化建议

1. **前端优化**
   - 使用虚拟滚动处理大列表（Runs、Steps）
   - 分页加载工件列表
   - 网络请求去重和缓存

2. **后端优化**
   - Playwright 浏览器池管理
   - 异步 Worker 处理队列
   - 工件压缩和定期清理
   - 数据库查询优化（索引）

3. **运维优化**
   - 容器化部署（已有 Docker Compose）
   - 监控 Worker 健康状态
   - 队列堆积告警

---

## 📝 下一步工作 (P1/P2)

- [ ] Artifacts 独立页面
- [ ] Schemas 管理页面
- [ ] Prompt Studio（模板和 LLM 设置）
- [ ] Data Factory（测试数据工厂）
- [ ] Audit Logs（完整审计日志）
- [ ] 虚拟滚动优化大列表
- [ ] 暗色主题支持
- [ ] 国际化 (i18n)

---

本文档为 P0 前端实现的完整指南，涵盖了与 Java Playwright 后端的集成方案。
