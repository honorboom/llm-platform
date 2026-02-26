# 完整端到端测试验证流程

## 🎯 验证目标

验证整个链路是否通畅：
```
用户对话 → 自动检测URL → Playwright分析页面 → 存储快照
    ↓
系统提示注入页面上下文 → AI生成脚本 → 用户可引用已分析的页面信息
    ↓
执行脚本 → 记录页面使用统计 → 输出测试结果 → 继续对话
```

---

## 📋 准备工作

### 1. 启动数据库
```bash
# 初始化数据库
mysql -h localhost -u root -p < src/main/resources/init.sql
```

### 2. 启动后端
```bash
# 方式1：IDE 启动
# 在你的 IDE 中启动 Spring Boot 应用

# 方式2：命令行
mvn spring-boot:run
```

验证后端启动成功：
```bash
curl -s http://localhost:8081/api/projects | jq '.'
# 应返回项目列表（可能为空）
```

### 3. 启动前端
```bash
cd frontend
npm install  # 如果未安装依赖
npm run dev
```

验证前端启动成功：
```
http://localhost:5173
# 页面应正常加载
```

---

## 🧪 完整测试流程

### Step 1: 创建测试项目

**API 调用**
```bash
curl -X POST http://localhost:8081/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "测试项目",
    "baseUrl": "https://example.com",
    "allowedDomains": ["example.com"],
    "description": "用于E2E测试的项目"
  }'
```

**记录响应中的 `projectId`（如：`proj-xxx`）**

验证：
```bash
curl http://localhost:8081/api/projects
# 应包含新建的项目
```

---

### Step 2: 创建对话会话

**API 调用**
```bash
curl -X POST http://localhost:8081/api/chat/sessions \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "proj-xxx",  # 替换为实际的 projectId
    "title": "登录流程测试"
  }'
```

**记录响应中的 `sessionId`（如：`session-yyy`）**

验证：
```bash
curl http://localhost:8081/api/chat/sessions?projectId=proj-xxx
# 应包含新建的会话
```

---

### Step 3: 发送包含 URL 的消息（触发页面分析）

这是核心测试点！

**API 调用**
```bash
curl -X POST http://localhost:8081/api/chat/sessions/session-yyy/send \
  -H "Content-Type: application/json" \
  -d '{
    "message": "请帮我测试一下 https://example.com/login 的登录功能，需要输入用户名和密码",
    "testUrl": null
  }'
```

**预期结果：**
- ✅ 后端日志应显示：
  ```
  自动分析页面: url=https://example.com/login
  页面分析完成: projectId=proj-xxx, url=https://example.com/login, snapshotId=snap-xxx, elements=N
  ```
- ✅ 响应应包含 `pageContext` 字段，如：
  ```json
  {
    "pageContext": {
      "pageCount": 1,
      "pages": [
        {
          "snapshotId": "snap-xxx",
          "url": "https://example.com/login",
          "title": "登录页面",
          "elements": [
            {"label": "用户名", "selector": "name=username", "type": "input"},
            {"label": "密码", "selector": "name=password", "type": "input"},
            {"label": "登录", "selector": "text=登录", "type": "button"}
          ],
          "forms": [...],
          "links": [...]
        }
      ]
    }
  }
  ```

**验证数据库：**
```sql
-- 检查快照是否被保存
SELECT id, url, title, total_elements, created_at
FROM page_snapshots
WHERE project_id = 'proj-xxx'
ORDER BY created_at DESC;

-- 应看到一条记录，total_elements 应该 > 0
```

**前端验证：**
- 打开前端 http://localhost:5173
- 选择项目
- 创建/选择会话
- 发送消息：`请帮我测试一下 https://example.com/login 的登录功能`
- 验证：
  - ✅ 消息显示在对话历史中
  - ✅ 看到浏览器控制台显示：`已分析 1/1 个页面快照`
  - ✅ AI 回复应该包含页面信息

---

### Step 4: 验证页面上下文注入到系统提示

**API 调用 - 请求生成 DSL**
```bash
curl -X POST http://localhost:8081/api/llm/generate-dsl \
  -H "Content-Type: application/json" \
  -d '{
    "intentText": "登录用户名admin，密码123456",
    "projectId": "proj-xxx"
  }'
```

**预期结果：**
- ✅ 后端日志应显示：
  ```
  页面上下文已准备: projectId=proj-xxx, pageCount=1
  LLM 已生成 DSL（包含页面上下文）: projectId=proj-xxx
  ```
- ✅ 响应应包含有效的 DSL JSON，如：
  ```json
  {
    "id": "test-xxx",
    "version": 1,
    "name": "登录测试",
    "steps": [
      {
        "id": "step-1",
        "type": "ui.goto",
        "params": {"url": "https://example.com/login"}
      },
      {
        "id": "step-2",
        "type": "ui.fill",
        "params": {"selector": "name=username", "value": "admin"}
      },
      ...
    ]
  }
  ```

**关键验证点：**
- ✅ DSL 中使用的选择器应该来自页面快照（如 `name=username` 而不是 `css selector`）
- ✅ LLM 应该正确识别了页面元素

---

### Step 5: 执行测试脚本（测试回调机制）

**API 调用 - 创建并执行运行**
```bash
# 方式1：直接从意图创建并执行
curl -X POST http://localhost:8081/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "proj-xxx",
    "intentText": "登录用户名admin，密码123456",
    "callbackSessionId": "session-yyy",  # 关键：指定回调会话
    "triggeredBy": "chat"
  }'
```

**记录响应中的 `runId`（如：`run-zzz`）**

**预期结果：**
- ✅ 后端日志应显示：
  ```
  ========== 开始执行测试: runId=run-zzz ==========
  DSL 解析成功: runId=run-zzz, stepCount=N
  开始执行步骤序列: runId=run-zzz, 总步骤数=N
    [步骤 1] 类型: ui.goto, ID: step-1, 参数: {...}
    [步骤 2] 类型: ui.fill, ID: step-2, 参数: {...}
    ...
  运行已完成: runId=run-zzz, result=PASS, timingMs=XXXX
  ```

**验证数据库 - 检查回调结果：**
```sql
-- 检查是否有新消息被添加到对话
SELECT id, role, content, created_at
FROM chat_messages
WHERE session_id = 'session-yyy'
ORDER BY created_at DESC
LIMIT 5;

-- 应看到新消息：
-- role = 'assistant'
-- content 应包含 "**测试执行完成**" 等回调内容
```

**前端验证：**
- 回到前端对话页面
- 刷新或查看对话历史
- 验证：
  - ✅ 看到执行结果消息自动添加到对话历史
  - ✅ 消息格式包含：执行结果、摘要、运行 ID、状态、耗时等
  - ✅ 消息中应有 ✅ 或 ❌ 表示成功或失败

---

### Step 6: 验证页面使用统计

**API 调用 - 获取运行详情**
```bash
curl http://localhost:8081/api/runs/run-zzz
```

**预期结果：**
- ✅ 响应中应包含 `summaryJson`，格式如：
  ```json
  {
    "totalSteps": 5,
    "passedCount": 5,
    "failedCount": 0,
    "totalTimeMs": 8500,
    "timestamp": "2026-02-12T10:30:00"
  }
  ```

**验证数据库 - 检查页面快照使用统计：**
```sql
-- 检查页面快照的使用计数
SELECT id, url, usage_count, last_used_at
FROM page_snapshots
WHERE project_id = 'proj-xxx';

-- usage_count 应该增加（至少为 1）

-- 检查页面快照引用记录
SELECT snapshot_id, ref_type, element_ids, created_at
FROM page_snapshot_refs
WHERE run_id = 'run-zzz';

-- 应看到对应的引用记录
```

---

### Step 7: 验证完整对话流程（继续对话）

**API 调用 - 继续对话**
```bash
curl -X POST http://localhost:8081/api/chat/sessions/session-yyy/send \
  -H "Content-Type: application/json" \
  -d '{
    "message": "现在测试创建新项目的功能"
  }'
```

**预期结果：**
- ✅ 系统应该记得前面分析过的页面
- ✅ AI 应该在新的 DSL 生成中继续使用已有的页面快照
- ✅ 后端日志应显示：
  ```
  页面上下文已准备: projectId=proj-xxx, pageCount=1
  LLM 已生成 DSL（包含页面上下文）: projectId=proj-xxx
  ```

**前端验证：**
- 在对话页面输入新消息
- 验证：
  - ✅ AI 回复应该基于已有的页面信息
  - ✅ 对话历史应该保持完整

---

## ✅ 测试验收标准

| 检查项 | 验收标准 | 状态 |
|--------|---------|------|
| **URL 自动检测** | 消息中的 URL 被自动识别 | ✅/❌ |
| **页面自动分析** | 后端日志显示页面分析完成 | ✅/❌ |
| **快照数据保存** | page_snapshots 表有新记录 | ✅/❌ |
| **上下文注入 Prompt** | LLM 生成的 DSL 使用真实选择器 | ✅/❌ |
| **DSL 有效性** | 返回的 DSL 是有效的 JSON | ✅/❌ |
| **执行完成** | 运行状态为 DONE，结果为 PASS/FAIL | ✅/❌ |
| **回调机制** | 执行结果自动添加到对话历史 | ✅/❌ |
| **消息持久化** | chat_messages 表有新消息 | ✅/❌ |
| **使用统计** | page_snapshot_refs 表有新记录 | ✅/❌ |
| **对话继续** | 后续消息使用已有的页面信息 | ✅/❌ |

---

## 🔧 故障排查

### 问题1: 页面分析失败

**症状：** 后端日志显示 `页面分析失败`

**排查步骤：**
```bash
# 检查 URL 是否可访问
curl -I https://example.com/login

# 检查 Playwright 是否正确安装
mvn dependency:tree | grep playwright

# 查看详细错误日志
# 在 application.yml 中设置
logging:
  level:
    com.llm.testplatform.service.PageAnalysisService: DEBUG
```

---

### 问题2: LLM 生成的 DSL 不使用真实选择器

**症状：** DSL 中的选择器是猜测的，而不是来自页面快照

**排查步骤：**
```bash
# 检查页面快照是否被正确保存
mysql> SELECT COUNT(*) FROM page_snapshots WHERE project_id = 'proj-xxx';
# 应返回 > 0

# 检查系统提示是否包含页面信息
# 在 LlmService 中添加日志
log.info("系统提示内容: {}", systemPrompt);

# 检查 LLM API 是否正确集成
# 确保 ANTHROPIC_AUTH_TOKEN 环境变量已设置
```

---

### 问题3: 执行结果未回写到对话

**症状：** 执行完成后，对话中没有看到结果消息

**排查步骤：**
```bash
# 检查运行是否有 callbackSessionId
mysql> SELECT id, callback_session_id FROM runs WHERE id = 'run-zzz';
# 应显示 callback_session_id 不为 NULL

# 检查回调是否被调用
# 在 ExecutionService 中检查日志
log.info("调用执行完成回调...");

# 检查 chat_messages 表是否有新消息
mysql> SELECT * FROM chat_messages WHERE session_id = 'session-yyy'
       ORDER BY created_at DESC LIMIT 1;
```

---

## 📊 性能验收标准

| 指标 | 目标 | 测试方法 |
|------|------|---------|
| 页面分析耗时 | < 10 秒 | 检查日志中的耗时 |
| DSL 生成耗时 | < 5 秒 | 检查 LLM API 响应时间 |
| 消息加载耗时 | < 1 秒 | 检查 chat_messages 查询时间 |
| 快照存储大小 | < 2 MB | 检查数据库表大小 |
| 对话历史消息数 | ≤ 100 | 检查 CONTEXT_WINDOW_SIZE |

---

## 🎉 成功标志

当以下所有条件都满足时，说明整个链路完整可用：

✅ 页面自动分析成功，快照保存到数据库
✅ 页面信息自动注入到系统提示
✅ LLM 生成的 DSL 使用真实选择器
✅ 测试脚本成功执行
✅ 执行结果自动回写到对话历史
✅ 对话可以继续，且后续消息使用已分析的页面信息
✅ 所有数据（会话、消息、快照、引用）持久化到数据库

---

## 📝 测试记录模板

使用此模板记录你的测试结果：

```markdown
# E2E 测试记录

**测试日期：** 2026-02-12
**测试人员：** [Name]
**项目 ID：** proj-xxx
**会话 ID：** session-yyy

## 测试步骤执行情况

### Step 1: 创建项目
- [ ] API 调用成功
- [ ] 响应包含 projectId
- 记录的 projectId: _______________

### Step 2: 创建会话
- [ ] API 调用成功
- [ ] 响应包含 sessionId
- 记录的 sessionId: _______________

### Step 3: 发送 URL 消息
- [ ] 消息发送成功
- [ ] 后端日志显示页面分析
- [ ] 数据库有快照记录
- 记录的 snapshotId: _______________

### Step 4: 生成 DSL
- [ ] DSL 生成成功
- [ ] DSL 使用真实选择器
- [ ] 响应包含 pageContext

### Step 5: 执行测试
- [ ] 运行创建成功
- [ ] 执行状态为 DONE
- [ ] 执行结果为 PASS/FAIL
- 记录的 runId: _______________

### Step 6: 验证回调
- [ ] 对话中出现执行结果消息
- [ ] 消息持久化到数据库
- [ ] 使用统计已更新

### Step 7: 继续对话
- [ ] 新消息发送成功
- [ ] AI 使用已有的页面信息
- [ ] 完整对话流程验证

## 数据库验证

```sql
-- 快照检查
SELECT COUNT(*) as snapshot_count FROM page_snapshots WHERE project_id = 'proj-xxx';

-- 消息检查
SELECT COUNT(*) as message_count FROM chat_messages WHERE session_id = 'session-yyy';

-- 运行检查
SELECT COUNT(*) as run_count FROM runs WHERE callback_session_id = 'session-yyy';

-- 引用检查
SELECT COUNT(*) as ref_count FROM page_snapshot_refs WHERE run_id = 'run-zzz';
```

## 总体评分

- 数据完整性: ___/10
- 功能完整性: ___/10
- 性能表现: ___/10
- **总体评分: ___/30**

## 备注

[任何问题或观察记录]
```
