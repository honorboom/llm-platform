# LLM 测试平台 - 后端实现总结

本文档总结了 LLM 测试平台后端的完整实现，包括所有 API 接口、服务层实现和配置说明。

## 一、项目架构概览

```
后端 (Java + Spring Boot 3.3.0)
├── Controller 层 (REST API)
│   ├── ProjectController (项目管理)
│   ├── TestCaseController (测试用例)
│   ├── RunController (运行管理) ← 核心
│   ├── LlmController (LLM 集成)
│   └── UIController (UI 交互)
├── Service 层 (业务逻辑)
│   ├── ProjectService
│   ├── TestCaseService
│   ├── RunService
│   ├── LlmService (LLM 驱动)
│   ├── ExecutionService (执行引擎)
│   └── WorkerService (异步队列)
├── Executor 层 (核心执行)
│   ├── UIExecutor (Playwright)
│   └── ApiExecutor (OkHttp)
├── LLM Provider 层
│   └── AnthropicLlmProvider (Claude API)
└── 异常处理
    └── GlobalExceptionHandler (统一异常处理)
```

## 二、已实现的 API 接口

### 2.1 项目管理 API

#### 创建项目
```bash
POST /api/projects
Content-Type: application/json

{
  "name": "项目名称",
  "baseUrl": "https://example.com",
  "allowedDomains": ["example.com", "api.example.com"],
  "environment": "test",  // optional: test, stage, prod
  "description": "项目描述"
}

响应: 201 Created
{
  "id": "uuid",
  "name": "项目名称",
  "baseUrl": "https://example.com",
  ...
}
```

#### 获取所有项目
```bash
GET /api/projects

响应: 200 OK
[
  {
    "id": "uuid",
    "name": "项目1",
    ...
  },
  ...
]
```

#### 获取单个项目
```bash
GET /api/projects/{id}

响应: 200 OK
{
  "id": "uuid",
  ...
}
```

#### 更新项目
```bash
PUT /api/projects/{id}
Content-Type: application/json

{
  "name": "新名称",
  "baseUrl": "https://new-url.com",
  ...
}
```

#### 删除项目
```bash
DELETE /api/projects/{id}

响应: 200 OK
{
  "message": "项目已删除"
}
```

#### 测试项目连接
```bash
POST /api/projects/{id}/test-connectivity

响应: 200 OK
{
  "message": "连接测试成功"
}
```

### 2.2 测试用例 API

#### 创建测试用例
```bash
POST /api/testcases
Content-Type: application/json

{
  "projectId": "uuid",
  "name": "用例名称",
  "description": "用例描述",
  "tags": ["smoke", "critical"],
  "dslJson": "{...}"  // 完整的 DSL JSON
}

响应: 201 Created
```

#### 获取所有测试用例
```bash
GET /api/testcases?projectId=uuid  // optional 过滤

响应: 200 OK
[
  {
    "id": "uuid",
    "name": "用例名称",
    ...
  }
]
```

#### 获取单个测试用例
```bash
GET /api/testcases/{id}

响应: 200 OK
```

#### 删除测试用例
```bash
DELETE /api/testcases/{id}

响应: 200 OK
```

### 2.3 运行管理 API (核心)

#### 创建运行 - 两种方式

**方式 1: 基于意图文本（LLM 生成 DSL）**
```bash
POST /api/runs
Content-Type: application/json

{
  "projectId": "uuid",
  "intentText": "请测试用户登录功能，使用邮箱和密码登录",
  "triggeredBy": "manual"
}

响应: 201 Created
{
  "id": "run-uuid",
  "status": "QUEUED",
  "llmPlan": "{...}"  // LLM 生成的 DSL
}
```

**方式 2: 基于已保存的测试用例**
```bash
POST /api/runs
Content-Type: application/json

{
  "projectId": "uuid",
  "testcaseId": "testcase-uuid",
  "triggeredBy": "api"
}

响应: 201 Created
{
  "id": "run-uuid",
  "status": "QUEUED"
}
```

#### 获取运行详情
```bash
GET /api/runs/{id}

响应: 200 OK
{
  "id": "run-uuid",
  "projectId": "project-uuid",
  "testcaseId": null,
  "status": "RUNNING",  // QUEUED, RUNNING, DONE, ERROR
  "result": null,       // PASS, FAIL, ERROR
  "createdAt": "2024-02-10T12:00:00",
  "startedAt": "2024-02-10T12:00:05",
  "endedAt": null,
  "llmPlan": "{...}",
  "summary": "{...}"
}
```

#### 列表所有运行（支持过滤）
```bash
GET /api/runs?projectId=uuid&status=DONE

响应: 200 OK
[...]
```

#### 获取运行的步骤详情
```bash
GET /api/runs/{id}/steps

响应: 200 OK
[
  {
    "id": "step-uuid",
    "stepId": "s1",
    "status": "PASS",
    "error": null,
    "timingMs": 1500,
    ...
  },
  ...
]
```

#### 删除运行
```bash
DELETE /api/runs/{id}

响应: 200 OK
```

### 2.4 LLM 对话 API

#### 生成 DSL
```bash
POST /api/llm/generate-dsl
Content-Type: application/json

{
  "intent": "请测试用户登录功能"
}

响应: 200 OK
{
  "meta": {...},
  "steps": [...],
  ...
}
```

#### LLM 对话
```bash
POST /api/llm/chat
Content-Type: application/json

{
  "intent": "如何使用这个平台?"
}

响应: 200 OK
{
  "content": "这是 AI 助手的回复..."
}
```

## 三、核心服务实现

### 3.1 RunService (运行管理)

**关键方法:**
- `createRun(CreateRunRequest)` - 创建新运行
- `updateRunStatus(String, RunStatus)` - 更新运行状态
- `updateRunResult(String, RunResult, String)` - 更新最终结果
- `updateRunLlmPlan(String, String)` - 保存 LLM 生成的 DSL ✓ 新增
- `getRunById(String)` - 获取运行详情
- `getRunsByProjectId(String)` - 按项目过滤
- `getStepResults(String)` - 获取步骤详情

### 3.2 LlmService (LLM 驱动)

**关键方法:**
- `generateDsl(String, String)` - 生成 DSL
- `createRunFromIntent(String, String)` - 基于意图创建运行

**工作流程:**
1. 接收用户的中文意图
2. 调用 AnthropicLlmProvider (Claude API)
3. LLM 生成结构化 DSL
4. DslValidator 校验 DSL
5. 保存到 Run 模型
6. 入队到 Redis 供 Worker 消费

### 3.3 ExecutionService (执行引擎)

**关键方法:**
- `executeDsl(String, String)` - 执行 DSL

**执行流程:**
1. 解析 DSL
2. 遍历步骤列表
3. 根据步骤类型路由：
   - UI 步骤 → UIExecutor (Playwright)
   - API 步骤 → ApiExecutor (OkHttp)
4. 捕获工件 (截图、trace、日志)
5. 生成汇总结果

### 3.4 WorkerService (异步队列)

**工作机制:**
1. 后端启动时创建异步 Worker 线程
2. 前端 POST /api/runs 时，RunController 将运行 ID 入队到 Redis
3. Worker 线程持续轮询 Redis 队列
4. 取出运行 ID，调用 ExecutionService 执行
5. 更新数据库中的 Run 状态和结果

**配置:**
```yaml
worker:
  enabled: true
  poll-interval: 5000  # 每 5 秒轮询一次
```

## 四、全局异常处理

实现了 `GlobalExceptionHandler` 统一处理所有异常：

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    // 处理 ValidationException (400)
    // 处理 ExecutionException (500)
    // 处理 LlmException (400)
    // 处理 TestPlatformException (400)
    // 处理 JSON 解析异常 (400)
    // 处理其他异常 (500)
}
```

**错误响应格式:**
```json
{
  "timestamp": "2024-02-10T12:00:00",
  "status": 400,
  "error": "ValidationException",
  "message": "详细错误信息",
  "path": "/api/runs"
}
```

## 五、LLM 集成 (Anthropic Claude)

### 5.1 配置

```yaml
llm:
  api-key: ${ANTHROPIC_AUTH_TOKEN}
  base-url: https://api.anthropic.com
  model: claude-opus-4-6
```

### 5.2 工作流程

1. 前端发送用户意图：`"请测试用户登录功能"`
2. LlmService 构建系统提示（包含 DSL 规范、示例）
3. AnthropicLlmProvider 调用 Claude API
4. Claude 生成 Test DSL (JSON)
5. DslValidator 验证 DSL 的有效性和安全性
6. 返回给前端或保存到 Run

### 5.3 系统提示内容

包含以下约束：
- 必须输出有效的 JSON
- 所有 URL 必须在白名单域名内
- 支持的步骤类型和选择器格式
- DSL 版本和预算限制

## 六、启动和运行

### 6.1 前置条件

- Java 17+
- MySQL 8.2+
- Redis 7.x+
- Anthropic Claude API Key

### 6.2 启动后端

```bash
# 从项目根目录
mvn clean package
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar

# 或者使用 IDE 直接运行 Application.java
```

### 6.3 验证启动

应该看到：
```
======================================
LLM 测试平台已启动
======================================
后端 API 地址: http://localhost:8081/api
Swagger 文档: http://localhost:8081/swagger-ui.html
======================================
```

### 6.4 测试 API

执行测试脚本：
```bash
bash test-api.sh
```

## 七、完整工作流示例

### 场景：用户通过意图文本创建和执行测试

**第 1 步：创建项目**
```bash
POST /api/projects
{
  "name": "OKX 交易所测试",
  "baseUrl": "https://www.okx.com",
  "allowedDomains": ["okx.com", "api.okx.com"]
}
→ 返回 projectId
```

**第 2 步：创建运行（LLM 生成 DSL）**
```bash
POST /api/runs
{
  "projectId": "xxx",
  "intentText": "测试 OKX 用户登录流程，验证邮箱登录和 2FA 验证",
  "triggeredBy": "manual"
}
→ 返回 runId, llmPlan (Claude 生成的 DSL)
```

**第 3 步：Worker 自动处理**
- Worker 从队列取出 runId
- 调用 ExecutionService.executeDsl()
- UIExecutor 使用 Playwright 执行 UI 步骤
- ApiExecutor 使用 OkHttp 执行 API 步骤
- 捕获截图、trace、日志等工件

**第 4 步：查询结果**
```bash
GET /api/runs/{runId}
→ 返回: status=DONE, result=PASS/FAIL

GET /api/runs/{runId}/steps
→ 返回: 每个步骤的执行结果、错误信息等
```

## 八、完成的工作清单

✓ **RunController 增强**
- 支持 intentText 参数处理
- 支持 testcaseId 参数处理
- 支持 projectId 和 status 过滤
- 添加 DELETE 接口删除运行

✓ **全局异常处理**
- GlobalExceptionHandler 实现
- 统一错误响应格式
- 细分异常类型处理

✓ **ProjectController 增强**
- 添加数据验证
- 改进日志记录

✓ **TestCaseController 增强**
- 添加数据验证
- 支持 DELETE 接口
- 改进日志记录

✓ **RunService 扩展**
- 新增 updateRunLlmPlan() 方法
- 完善日志记录

✓ **LlmService 完善**
- 正确保存 LLM 生成的 DSL
- 完整的意图到 DSL 的转换流程

✓ **Application 启动**
- 启用 Worker 自动启动
- 添加启动日志和信息

✓ **LlmProvider (AnthropicLlmProvider)**
- 完整的 Claude API 集成
- 系统提示词构建
- 响应解析和 JSON 提取
- 错误处理

## 九、测试建议

### 单元测试场景

1. **创建项目验证**
   - 正常创建
   - 缺少必填字段
   - 重复名称

2. **创建运行验证**
   - 基于 intentText
   - 基于 testcaseId
   - 缺少必填字段

3. **异常处理**
   - JSON 解析错误
   - 无效的 LLM API Key
   - Redis 连接失败
   - MySQL 连接失败

### 集成测试场景

1. **完整流程**
   - 创建项目 → 创建运行 → 查询结果

2. **并发执行**
   - 同时提交多个运行
   - 验证 Worker 正确处理

3. **DSL 验证**
   - 验证 LLM 生成的 DSL
   - 验证 DSL 安全性约束

## 十、下一步（可选优化）

1. 添加 Swagger/OpenAPI 文档
2. 实现分页查询
3. 添加运行历史对比
4. 实现工件下载接口
5. 添加性能指标收集
6. 实现批量运行
7. 添加通知/告警功能
8. 实现报告生成功能

---

**文档更新时间**: 2024-02-10
**版本**: 0.1.0
**状态**: ✓ 核心功能完成
