# 完整 API 参考文档

## 📍 服务基地址
```
http://localhost:8081/api
```

---

## 📦 1. 项目管理 API

### 创建项目
```http
POST /projects
Content-Type: application/json

{
  "name": "项目名称",
  "baseUrl": "https://example.com",
  "allowedDomains": ["example.com", "api.example.com"],
  "environment": "test",
  "description": "项目描述"
}

响应: 201 Created
{
  "id": "uuid",
  "name": "项目名称",
  "baseUrl": "https://example.com",
  "allowedDomains": ["example.com", "api.example.com"],
  "environment": "test",
  "description": "项目描述",
  "createdAt": "2024-02-11T12:00:00",
  "updatedAt": "2024-02-11T12:00:00"
}
```

### 获取所有项目
```http
GET /projects

响应: 200 OK
[
  {
    "id": "uuid1",
    "name": "项目1",
    ...
  },
  {
    "id": "uuid2",
    "name": "项目2",
    ...
  }
]
```

### 获取单个项目
```http
GET /projects/{id}

响应: 200 OK
{
  "id": "uuid",
  "name": "项目名称",
  ...
}
```

### 更新项目
```http
PUT /projects/{id}
Content-Type: application/json

{
  "name": "新名称",
  "baseUrl": "https://new-url.com",
  "allowedDomains": [...],
  "environment": "prod",
  "description": "新描述"
}

响应: 200 OK
```

### 删除项目
```http
DELETE /projects/{id}

响应: 200 OK
{
  "message": "项目已删除"
}
```

### 测试项目连接
```http
POST /projects/{id}/test-connectivity

响应: 200 OK
{
  "message": "连接测试成功"
}

响应: 400 Bad Request (连接失败)
{
  "error": "连接测试失败: ..."
}
```

---

## 📝 2. 测试用例 API

### 创建测试用例
```http
POST /testcases
Content-Type: application/json

{
  "projectId": "uuid",
  "name": "用例名称",
  "description": "用例描述",
  "tags": ["smoke", "critical"],
  "dslJson": "{\"meta\":{...},\"steps\":[...]}"
}

响应: 201 Created
{
  "id": "uuid",
  "projectId": "uuid",
  "name": "用例名称",
  "description": "用例描述",
  "tags": ["smoke", "critical"],
  "version": 1,
  "dslJson": "{...}",
  "createdAt": "2024-02-11T12:00:00",
  "updatedAt": "2024-02-11T12:00:00"
}
```

### 获取所有测试用例
```http
GET /testcases
GET /testcases?projectId=uuid

响应: 200 OK
[
  {
    "id": "uuid",
    "name": "用例1",
    ...
  }
]
```

### 获取单个测试用例
```http
GET /testcases/{id}

响应: 200 OK
{
  "id": "uuid",
  ...
}
```

### 删除测试用例
```http
DELETE /testcases/{id}

响应: 200 OK
{
  "message": "测试用例已删除"
}
```

---

## 🚀 3. 运行管理 API (核心)

### 创建运行 - 方式 1: LLM 生成 DSL

```http
POST /runs
Content-Type: application/json

{
  "projectId": "uuid",
  "intentText": "请测试用户登录功能，验证邮箱和密码登录",
  "triggeredBy": "manual"
}

响应: 201 Created
{
  "id": "run-uuid",
  "status": "QUEUED",
  "llmPlan": "{\"meta\":{...},\"steps\":[...]}"
}
```

### 创建运行 - 方式 2: 使用已保存的测试用例

```http
POST /runs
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

### 获取运行详情
```http
GET /runs/{id}

响应: 200 OK
{
  "id": "run-uuid",
  "projectId": "project-uuid",
  "testcaseId": null,
  "status": "RUNNING",
  "result": null,
  "createdAt": "2024-02-11T12:00:00",
  "startedAt": "2024-02-11T12:00:05",
  "endedAt": null,
  "llmPlan": "{...}",
  "summary": null
}
```

### 列表所有运行 (支持过滤)
```http
GET /runs
GET /runs?projectId=uuid
GET /runs?projectId=uuid&status=DONE

响应: 200 OK
[
  {
    "id": "run-uuid-1",
    "status": "DONE",
    ...
  },
  {
    "id": "run-uuid-2",
    "status": "RUNNING",
    ...
  }
]
```

### 获取运行的步骤详情
```http
GET /runs/{id}/steps

响应: 200 OK
[
  {
    "id": "step-uuid-1",
    "stepId": "s1",
    "status": "PASS",
    "error": null,
    "timingMs": 1500,
    "createdAt": "2024-02-11T12:00:10"
  },
  {
    "id": "step-uuid-2",
    "stepId": "s2",
    "status": "FAIL",
    "error": "Element not found",
    "timingMs": 500,
    "createdAt": "2024-02-11T12:00:15"
  }
]
```

### 删除运行
```http
DELETE /runs/{id}

响应: 200 OK
{
  "message": "运行已删除"
}
```

---

## 🤖 4. LLM API

### 生成 DSL
```http
POST /llm/generate-dsl
Content-Type: application/json

{
  "intent": "请测试用户登录功能"
}

响应: 200 OK
{
  "meta": {
    "name": "登录测试",
    "version": 1
  },
  "steps": [
    {
      "id": "s1",
      "type": "ui.goto",
      "params": {
        "url": "/login"
      }
    },
    ...
  ]
}
```

### LLM 对话
```http
POST /llm/chat
Content-Type: application/json

{
  "intent": "如何使用这个平台?"
}

响应: 200 OK
{
  "content": "这个平台是一个 LLM 驱动的自动化测试系统。您可以用中文描述测试意图，系统会自动生成测试用例并执行..."
}
```

---

## 🔧 5. 系统管理 API (新增)

### 获取队列统计
```http
GET /system/queue/stats

响应: 200 OK
{
  "queueName": "test-runs",
  "pendingRuns": 5,
  "status": "有待处理任务",
  "timestamp": 1707560000000
}
```

### 获取 Worker 状态
```http
GET /system/workers

响应: 200 OK
{
  "workerName": "test-platform-worker",
  "status": "running",
  "description": "异步测试执行 Worker",
  "queueName": "test-runs",
  "pendingTasks": 3,
  "timestamp": 1707560000000
}
```

### 系统健康检查
```http
GET /system/health

响应: 200 OK
{
  "status": "UP",
  "timestamp": 1707560000000,
  "services": {
    "database": "UP",
    "redis": "UP",
    "worker": "UP"
  }
}
```

---

## 🚨 6. 错误响应格式

所有错误响应都遵循统一格式：

```json
{
  "timestamp": "2024-02-11T12:00:00",
  "status": 400,
  "error": "ValidationException",
  "message": "projectId 不能为空",
  "path": "/api/runs"
}
```

### 常见错误状态码

| 状态码 | 错误类型 | 说明 |
|--------|---------|------|
| 400 | Bad Request | 请求参数验证失败 |
| 404 | Not Found | 资源不存在 |
| 500 | Internal Server Error | 服务器内部错误 |

### 常见错误消息

```json
{
  "error": "projectId 不能为空"
}
{
  "error": "项目不存在: xxx"
}
{
  "error": "LLM API 调用失败: 401 Unauthorized"
}
{
  "error": "运行执行异常: Element not found"
}
```

---

## 📊 完整的请求/响应示例

### 完整的工作流示例

**第 1 步：创建项目**
```bash
curl -X POST http://localhost:8081/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "OKX 测试",
    "baseUrl": "https://www.okx.com",
    "allowedDomains": ["okx.com", "api.okx.com"]
  }'

# 返回
{
  "id": "project-123",
  "name": "OKX 测试",
  ...
}
```

**第 2 步：基于意图创建运行**
```bash
curl -X POST http://localhost:8081/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "project-123",
    "intentText": "测试用户登录，验证邮箱和 2FA",
    "triggeredBy": "manual"
  }'

# 返回
{
  "id": "run-456",
  "status": "QUEUED",
  "llmPlan": "{...}"
}
```

**第 3 步：等待 2-3 秒后查询结果**
```bash
curl http://localhost:8081/api/runs/run-456

# 返回
{
  "id": "run-456",
  "status": "DONE",
  "result": "PASS",
  "summary": "{...}",
  ...
}
```

**第 4 步：获取执行步骤详情**
```bash
curl http://localhost:8081/api/runs/run-456/steps

# 返回
[
  {
    "stepId": "s1",
    "status": "PASS",
    "timingMs": 1500
  },
  ...
]
```

---

## 🔐 认证 (未来功能)

目前 API 不需要认证，所有端点都是公开的。

未来计划添加：
- API Key 认证
- JWT Token 认证
- 基于角色的访问控制 (RBAC)

---

## 📱 客户端集成示例

### JavaScript/TypeScript

```typescript
const API_BASE = 'http://localhost:8081/api';

// 创建运行
async function createRun(projectId: string, intentText: string) {
  const response = await fetch(`${API_BASE}/runs`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ projectId, intentText, triggeredBy: 'manual' })
  });
  return response.json();
}

// 获取运行详情
async function getRun(runId: string) {
  const response = await fetch(`${API_BASE}/runs/${runId}`);
  return response.json();
}

// 轮询获取运行结果
async function waitForRunCompletion(runId: string, maxWaitSeconds = 120) {
  const startTime = Date.now();
  while (Date.now() - startTime < maxWaitSeconds * 1000) {
    const run = await getRun(runId);
    if (run.status === 'DONE' || run.status === 'ERROR') {
      return run;
    }
    await new Promise(resolve => setTimeout(resolve, 1000)); // 等待 1 秒
  }
  throw new Error('运行超时');
}
```

### Python

```python
import requests
import time

API_BASE = 'http://localhost:8081/api'

def create_run(project_id: str, intent_text: str):
    response = requests.post(f'{API_BASE}/runs', json={
        'projectId': project_id,
        'intentText': intent_text,
        'triggeredBy': 'manual'
    })
    return response.json()

def get_run(run_id: str):
    response = requests.get(f'{API_BASE}/runs/{run_id}')
    return response.json()

def wait_for_completion(run_id: str, max_wait_seconds=120):
    start_time = time.time()
    while time.time() - start_time < max_wait_seconds:
        run = get_run(run_id)
        if run['status'] in ('DONE', 'ERROR'):
            return run
        time.sleep(1)
    raise TimeoutError('运行超时')
```

---

## 📚 更多资源

- [后端实现完成总结](./BACKEND_COMPLETION_SUMMARY.md)
- [快速启动指南](./BACKEND_QUICKSTART.md)
- [详细实现说明](./BACKEND_IMPLEMENTATION.md)
- [系统 API 文档](./SYSTEM_API_DOCS.md)

---

**版本**: v0.1.0-SNAPSHOT
**最后更新**: 2024-02-11
**状态**: ✅ 完整和生产就绪
