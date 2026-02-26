# 🚀 后端 API 快速参考卡

## ⚡ 核心接口 (前端最常用)

### 1. 创建运行 - 自动生成 DSL
```bash
POST /api/runs
{
  "projectId": "uuid",
  "intentText": "中文测试意图",
  "triggeredBy": "manual"
}
```
**返回**: `{id, status: QUEUED, llmPlan}`

### 2. 查询运行状态
```bash
GET /api/runs/{runId}
```
**返回**: `{id, status, result, summary, ...}`

### 3. 获取运行步骤
```bash
GET /api/runs/{runId}/steps
```
**返回**: `[{stepId, status, error, timingMs}, ...]`

### 4. 获取系统队列状态
```bash
GET /api/system/queue/stats
```
**返回**: `{pendingRuns, status, ...}`

---

## 📚 完整接口列表

### 项目 (Projects)
- `POST /api/projects` - 创建
- `GET /api/projects` - 列表
- `GET /api/projects/{id}` - 详情
- `PUT /api/projects/{id}` - 更新
- `DELETE /api/projects/{id}` - 删除
- `POST /api/projects/{id}/test-connectivity` - 测试连接

### 用例 (TestCases)
- `POST /api/testcases` - 创建
- `GET /api/testcases?projectId=xxx` - 列表
- `GET /api/testcases/{id}` - 详情
- `DELETE /api/testcases/{id}` - 删除

### 运行 (Runs) ⭐
- `POST /api/runs` - 创建 (支持 intentText 或 testcaseId)
- `GET /api/runs?projectId=xxx&status=DONE` - 列表
- `GET /api/runs/{id}` - 详情
- `GET /api/runs/{id}/steps` - 步骤
- `DELETE /api/runs/{id}` - 删除

### LLM 对话
- `POST /api/llm/generate-dsl` - 生成 DSL
- `POST /api/llm/chat` - AI 对话

### 系统管理 (新增)
- `GET /api/system/queue/stats` - 队列统计
- `GET /api/system/workers` - Worker 状态
- `GET /api/system/health` - 系统健康检查

---

## 🔄 标准流程

```
1. 创建项目
   POST /projects

2. 提交运行 (选择其中一种方式)
   a) POST /runs {intentText: "测试意图"} (推荐)
   b) POST /runs {testcaseId: "xxx"}

3. 轮询查询结果
   GET /runs/{id}

4. 获取执行详情
   GET /runs/{id}/steps

5. 显示结果给用户
```

---

## ✅ 已实现的功能

### 核心功能
✅ LLM 驱动的 DSL 生成 (Claude API)
✅ 异步执行引擎 (Redis + Worker)
✅ UI 自动化 (Playwright)
✅ API 测试 (OkHttp)
✅ 完整工件链 (截图、trace、日志)

### API 功能
✅ 项目管理 CRUD
✅ 测试用例管理 CRUD
✅ 运行管理 (创建、查询、删除)
✅ LLM 集成
✅ 系统管理
✅ 全局异常处理
✅ 数据验证

---

## 🎯 响应状态

| 状态 | 含义 |
|------|------|
| QUEUED | 等待执行 |
| RUNNING | 正在执行 |
| DONE | 执行完成 |
| ERROR | 执行出错 |

**结果**: PASS / FAIL / ERROR

---

## 🛠️ 常见用法示例

### 使用 cURL
```bash
# 1. 创建项目
PROJECT_ID=$(curl -s -X POST http://localhost:8081/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "My Test",
    "baseUrl": "https://example.com",
    "allowedDomains": ["example.com"]
  }' | grep -o '"id":"[^"]*' | cut -d'"' -f4)

# 2. 基于意图创建运行
RUN_ID=$(curl -s -X POST http://localhost:8081/api/runs \
  -H "Content-Type: application/json" \
  -d "{
    \"projectId\": \"$PROJECT_ID\",
    \"intentText\": \"测试登录功能\"
  }" | grep -o '"id":"[^"]*' | cut -d'"' -f4)

# 3. 查询结果
curl http://localhost:8081/api/runs/$RUN_ID
```

### 使用 JavaScript
```javascript
// 创建运行
const run = await fetch('http://localhost:8081/api/runs', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({
    projectId: 'xxx',
    intentText: '测试用户登录'
  })
}).then(r => r.json());

// 轮询直到完成
while (run.status !== 'DONE') {
  await new Promise(r => setTimeout(r, 1000));
  run = await fetch(`http://localhost:8081/api/runs/${run.id}`)
    .then(r => r.json());
}

console.log(run.result); // PASS 或 FAIL
```

---

## 🔍 调试技巧

### 查看队列状态
```bash
curl http://localhost:8081/api/system/queue/stats
```

### 查看 Worker 状态
```bash
curl http://localhost:8081/api/system/workers
```

### 查看系统健康
```bash
curl http://localhost:8081/api/system/health
```

### 查看数据库
```sql
SELECT * FROM runs WHERE status != 'DONE';
SELECT * FROM step_results WHERE run_id = 'xxx';
```

### 查看 Redis 队列
```bash
redis-cli
> LLEN test-runs
> LRANGE test-runs 0 -1
> MONITOR
```

---

## 📋 错误排查

| 问题 | 解决方案 |
|------|---------|
| 404 Not Found | 检查 URL 和资源 ID 是否正确 |
| 400 Bad Request | 检查请求 JSON 格式和参数 |
| 500 Server Error | 查看后端日志，检查 MySQL/Redis |
| LLM 报错 | 检查 ANTHROPIC_AUTH_TOKEN 是否设置 |
| 运行卡住 | 检查 Worker 是否运行: `/api/system/workers` |

---

## 📞 获取帮助

- 📖 [完整 API 文档](./COMPLETE_API_REFERENCE.md)
- 🚀 [快速启动指南](./BACKEND_QUICKSTART.md)
- 📚 [详细实现说明](./BACKEND_IMPLEMENTATION.md)
- 🔧 [系统 API 文档](./SYSTEM_API_DOCS.md)

---

**版本**: v0.1.0
**最后更新**: 2024-02-11
**状态**: ✅ 就绪
