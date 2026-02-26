# LLM 驱动的端到端测试平台 MVP

一个基于 Spring Boot 3 的、用 LLM 生成测试用例的自动化测试平台。支持 UI 自动化（Playwright）、API 测试、网络请求捕获、JSON Schema 校验等功能。

## 核心特性

- **LLM 驱动的测试生成**：用中文描述测试意图，平台调用 LLM 生成结构化 Test DSL
- **严格的 DSL 定义**：固定的 JSON 格式，支持 JSON Schema 校验和安全审计
- **双层执行架构**：
  - UI 执行器（Playwright Java）：浏览器交互、DOM 断言、trace 生成
  - API 执行器（OkHttp）：HTTP 请求、JSON Schema 校验、脱敏日志
- **确定性裁决**：LLM 只生成 DSL，最终 pass/fail 由确定性执行器裁决
- **异步队列处理**：Redis + Redisson RQueue，支持多 worker 并发执行
- **证据链完整**：Playwright trace、截图、网络摘要、API dump、运行日志
- **生产级架构**：分层清晰、可扩展、可审计、支持 Docker Compose 一键部署

## 技术栈

| 层级 | 技术 | 版本 |
|-----|------|------|
| 应用框架 | Spring Boot | 3.2.0 |
| Java | OpenJDK | 17+ |
| 数据库 | PostgreSQL | 15 |
| 队列 | Redis + Redisson | 7 + 3.24.3 |
| UI 自动化 | Playwright Java | 1.40.0 |
| HTTP 客户端 | OkHttp | 4.11.0 |
| JSON 处理 | Jackson | 2.15.x |
| Schema 校验 | networknt json-schema-validator | 1.0.87 |
| LLM 集成 | OpenAI-compatible API | - |
| 容器化 | Docker & Docker Compose | - |

## 快速开始

### 前置条件

- Docker 和 Docker Compose
- OpenAI API Key（或兼容的 LLM API）
- Java 17+（本地开发）
- Maven 3.9+（本地开发）

### 方式一：Docker Compose 一键启动（推荐）

```bash
# 1. 复制配置文件
cp .env.example .env

# 2. 配置 LLM API Key
vim .env
# 设置 LLM_API_KEY=sk-your-key

# 3. 启动所有服务
docker-compose up -d

# 4. 检查状态
docker-compose ps
docker-compose logs -f api

# 5. 等待应用启动完成（约 30 秒）
# 当看到 "Application started" 日志时，表示启动成功
```

服务地址：
- API: http://localhost:8080
- 数据库: localhost:5432
- Redis: localhost:6379

### 方式二：本地开发

```bash
# 1. 启动依赖服务
docker-compose up -d postgres redis

# 2. 配置环境变量
export LLM_API_KEY=sk-your-key
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/test_platform

# 3. 构建项目
mvn clean package

# 4. 启动 API 服务
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar

# 5. 在另一个终端启动 Worker（可选）
WORKER_ENABLED=true java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar
```

## API 使用指南

### 1. 创建项目

```bash
curl -X POST http://localhost:8080/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "E2E Test Suite",
    "baseUrl": "https://example.com",
    "allowedDomains": ["example.com", "api.example.com"]
  }'
```

响应：
```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "name": "E2E Test Suite",
  "baseUrl": "https://example.com",
  "allowedDomains": ["example.com", "api.example.com"],
  "createdAt": "2024-02-10T12:00:00"
}
```

### 2. 保存测试用例（可选）

```bash
curl -X POST http://localhost:8080/api/testcases \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "550e8400-e29b-41d4-a716-446655440000",
    "name": "Login Flow",
    "dslJson": "{\"meta\":{...},\"steps\":[...]}"
  }'
```

### 3. 提交测试运行

#### 方式A：使用已保存的测试用例

```bash
curl -X POST http://localhost:8080/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "550e8400-e29b-41d4-a716-446655440000",
    "testcaseId": "testcase-id-here"
  }'
```

#### 方式B：基于意图文本（LLM 生成）

```bash
curl -X POST http://localhost:8080/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "550e8400-e29b-41d4-a716-446655440000",
    "intentText": "请测试用户登录功能，使用邮箱和密码登录，然后检查是否成功进入仪表板"
  }'
```

响应：
```json
{
  "id": "run-uuid-here",
  "status": "QUEUED",
  "projectId": "550e8400-e29b-41d4-a716-446655440000"
}
```

### 4. 查询运行状态

```bash
curl http://localhost:8080/api/runs/run-uuid-here
```

响应：
```json
{
  "id": "run-uuid-here",
  "projectId": "550e8400-e29b-41d4-a716-446655440000",
  "status": "DONE",
  "result": "PASS",
  "createdAt": "2024-02-10T12:00:00",
  "startedAt": "2024-02-10T12:00:05",
  "endedAt": "2024-02-10T12:00:35",
  "summary": {
    "totalSteps": 8,
    "passedCount": 8,
    "failedCount": 0,
    "totalTimeMs": 30000
  }
}
```

### 5. 查看步骤详情

```bash
curl http://localhost:8080/api/runs/run-uuid-here/steps
```

### 6. 访问 Web UI

打开浏览器访问：http://localhost:8080/ui/runs

## Test DSL 规范

### DSL 结构

```json
{
  "meta": {
    "name": "测试名称",
    "description": "描述",
    "tags": ["smoke"],
    "version": 1
  },
  "data": {
    "user": "testuser@example.com",
    "password": "***"
  },
  "schemas": {
    "UserResponse": {
      "type": "object",
      "required": ["id", "name"],
      "properties": { ... }
    }
  },
  "budgets": {
    "max_steps": 60,
    "max_seconds": 180,
    "max_api_calls": 50
  },
  "steps": [
    { "id": "s1", "type": "ui.goto", "params": { ... } },
    { "id": "s2", "type": "ui.click", "params": { ... } },
    ...
  ]
}
```

### 支持的步骤类型

| 类型 | 说明 | 参数 |
|------|------|------|
| `ui.goto` | 导航到 URL | `url` (必需) |
| `ui.click` | 点击元素 | `selector` (必需) |
| `ui.fill` | 填充输入框 | `selector` (必需), `value` (必需) |
| `ui.expect_visible` | 期望元素可见 | `selector` (必需) |
| `ui.expect_text` | 期望看到文本 | `text` (必需) |
| `net.expect_request` | 期望捕获请求 | `match` (必需), `assert` (可选) |
| `api.request` | 发送 API 请求 | `request` (必需), `assert` (可选) |

### Selector 格式

支持三种格式：

```javascript
// 1. data-testid（推荐）
"selector": "data-testid=login-button"   // => [data-testid="login-button"]

// 2. CSS 选择器
"selector": "css=#email-input"           // => #email-input

// 3. 文本匹配
"selector": "text=登录"                  // => getByText("登录")
```

### 模板变量

在 `data` 部分定义变量，在 `value` 中使用 `{{key}}` 引用：

```json
{
  "data": {
    "user": "test@example.com",
    "password": "secret"
  },
  "steps": [
    {
      "id": "s1",
      "type": "ui.fill",
      "params": {
        "selector": "data-testid=email",
        "value": "{{user}}"
      }
    }
  ]
}
```

## 示例 DSL

### 1. 登录烟雾测试

参考 `examples/login_smoke.json`

### 2. API 合约测试

参考 `examples/api_contract.json`

## 完整 Demo 流程

```bash
#!/bin/bash

# 1. 创建项目
PROJECT_ID=$(curl -s -X POST http://localhost:8080/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Demo Project",
    "baseUrl": "https://demo.example.com",
    "allowedDomains": ["demo.example.com"]
  }' | jq -r '.id')

echo "项目已创建: $PROJECT_ID"

# 2. 提交基于意图的运行
RUN_ID=$(curl -s -X POST http://localhost:8080/api/runs \
  -H "Content-Type: application/json" \
  -d "{
    \"projectId\": \"$PROJECT_ID\",
    \"intentText\": \"请自动化测试登录流程\"
  }" | jq -r '.id')

echo "运行已提交: $RUN_ID"

# 3. 轮询查询状态
for i in {1..60}; do
  STATUS=$(curl -s http://localhost:8080/api/runs/$RUN_ID | jq -r '.status')
  RESULT=$(curl -s http://localhost:8080/api/runs/$RUN_ID | jq -r '.result')

  echo "[$i] 状态: $STATUS, 结果: $RESULT"

  if [ "$STATUS" = "DONE" ]; then
    break
  fi

  sleep 1
done

# 4. 获取详细结果
echo "=== 运行详情 ==="
curl -s http://localhost:8080/api/runs/$RUN_ID | jq .

echo "=== 步骤结果 ==="
curl -s http://localhost:8080/api/runs/$RUN_ID/steps | jq .
```

## 工件存储

执行完成后，artifacts 保存在 `/data/artifacts/{runId}/` 目录：

```
/data/artifacts/{runId}/
├── trace.zip                    # Playwright trace（完整录制）
├── screenshots/
│   ├── s1.png
│   ├── s2.png
│   └── ...
├── network/
│   └── requests.jsonl           # 网络请求/响应摘要
├── api/
│   ├── s1.json                  # API 请求/响应（脱敏）
│   └── s2.json
└── run.log                       # 运行日志
```

## 日志和诊断

### 查看日志

```bash
# API 日志
docker-compose logs -f api

# Worker 日志
docker-compose logs -f worker

# 数据库日志
docker-compose logs -f postgres
```

### 诊断问题

1. **LLM 生成失败**：检查 `LLM_API_KEY` 是否正确，网络连接是否正常
2. **执行失败**：查看 `run.summaryJson` 中的错误信息和 artifacts
3. **队列卡住**：检查 Redis 连接，查看 `SPRING_REDIS_HOST` 和 `SPRING_REDIS_PORT`

## 安全性考虑

1. **敏感信息脱敏**：
   - Authorization 头、Cookie、密码不落库明文
   - 日志中脱敏 Authorization/Cookie
   - API dump 中脱敏 Set-Cookie

2. **URL 白名单**：所有 URL 必须是相对路径或属于 `allowedDomains`

3. **DSL 安全校验**：
   - 使用 JSON Schema 校验 DSL 格式
   - 检查 budgets 是否合理（防止资源耗尽）
   - 检查 selector 格式是否合法

4. **认证**：API Key 从环境变量注入（计划支持）

## 扩展和定制

### 添加新的步骤类型

1. 在 Executor 接口中定义新的步骤处理
2. 在对应的 Executor 实现中添加逻辑
3. 更新 DSL Schema 文档

### 集成自定义 LLM

实现 `LlmProvider` 接口，替换 `OpenAiLlmProvider`

### 自定义 artifacts 存储

修改 `ArtifactPathUtil` 或实现新的存储后端

## 测试

### 单元测试

```bash
mvn test
```

测试覆盖：
- DSL JSON Schema 校验
- Selector 解析
- API 步骤的 schema 校验

### 集成测试

```bash
docker-compose up -d
# 运行示例 DSL，检查结果
```

## 故障排查

### 问题：Worker 没有处理队列任务

**解决**：
1. 检查 `WORKER_ENABLED=true`
2. 检查 Redis 连接正常
3. 查看 worker 日志：`docker-compose logs -f worker`

### 问题：Playwright 超时

**解决**：
1. 增加 `PLAYWRIGHT_TIMEOUT` 值（毫秒）
2. 检查网络和被测应用是否正常响应
3. 查看 trace.zip 了解具体卡在哪一步

### 问题：PostgreSQL 连接错误

**解决**：
1. 检查数据库是否启动：`docker-compose ps postgres`
2. 检查连接字符串是否正确
3. 检查数据库凭证

## 贡献指南

欢迎 PR 和 Issue！

主要改进方向：
- 支持更多 LLM provider（Anthropic、Azure 等）
- 改进网络请求捕获和匹配
- 支持流量录制和回放
- 性能优化和并发处理
- 前端 UI 增强

## 许可

MIT License

## 联系和支持

- 文档：见本 README
- 问题报告：提交 Issue
- 功能建议：讨论区

---

**注意**：这是一个 MVP 版本，旨在演示概念和架构。生产使用前请进行充分的测试和安全审计。
