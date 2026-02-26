# 快速启动指南

## 🚀 5分钟快速验证完整链路

### 前置条件
- MySQL 8.0+ 已启动
- Java 17+ 已安装
- Node.js 16+ 已安装
- 网络可访问 https://example.com（或其他测试网站）

### Step 1: 初始化数据库 (1分钟)

```bash
# 进入项目目录
cd d:\project\mock_dsp_demo\llm-platform

# 初始化数据库
mysql -h localhost -u root -p < src/main/resources/init.sql
# 输入密码（默认：757888）
```

### Step 2: 启动后端 (1分钟)

```bash
# 在 IDE 中打开项目
# 找到主类：com.llm.testplatform.LlmTestPlatformApplication
# 点击 Run 按钮启动

# 或者命令行启动：
mvn spring-boot:run
```

**验证后端启动成功：**
```bash
curl -s http://localhost:8081/api/projects | head -20
# 应显示项目列表 JSON
```

### Step 3: 启动前端 (1分钟)

```bash
# 新开一个终端
cd frontend
npm run dev
```

**打开浏览器：** http://localhost:5173

### Step 4: 完整流程验证 (2分钟)

#### 方式1：前端快速测试
```
1. 打开 http://localhost:5173
2. 创建一个项目（名称：Test, URL: https://example.com）
3. 创建一个对话会话
4. 发送消息：
   "请帮我测试一下 https://example.com 的登录功能"
5. 查看系统反应：
   ✅ 应看到 "已分析 1/1 个页面快照"
   ✅ AI 回复应包含页面信息
```

#### 方式2：API 快速测试
使用 `E2E_TEST_GUIDE.md` 中的 curl 命令进行 API 测试

---

## 📂 项目文件结构概览

```
llm-platform/
├── src/main/java/com/llm/testplatform/
│   ├── service/
│   │   ├── ChatContextService.java          ← 对话上下文（URL检测+页面分析）
│   │   ├── PageAnalysisService.java         ← 页面分析（Playwright）
│   │   ├── PageContextService.java          ← 页面上下文管理
│   │   ├── LlmService.java                  ← LLM集成（DSL生成）
│   │   └── ExecutionService.java            ← 测试执行+回调
│   ├── listener/
│   │   ├── ExecutionCallback.java           ← 回调接口（新增）
│   │   └── ChatExecutionCallback.java       ← 对话回调实现（新增）
│   └── controller/
│       ├── ChatController.java              ← 对话API
│       └── ProjectController.java           ← 项目API
├── frontend/
│   └── src/components/
│       ├── ChatArea.tsx                     ← 对话组件（URL分析）
│       └── InputBox.tsx                     ← 输入框
├── E2E_TEST_GUIDE.md                        ← 详细测试流程
└── IMPLEMENTATION_STATUS.md                 ← 实现状态报告
```

---

## 🔍 关键代码位置速查

| 功能 | 文件 | 方法 |
|------|------|------|
| **URL自动检测** | ChatContextService.java | detectUrlsInMessage() |
| **页面自动分析** | ChatContextService.java | sendMessage() 行 77-86 |
| **Playwright分析** | PageAnalysisService.java | analyzePage() |
| **上下文注入Prompt** | ChatContextService.java | buildSystemPrompt() 行 189-220 |
| **DSL生成** | LlmService.java | generateDsl() |
| **执行回调** | ExecutionService.java | executeDsl() 行 98-103 |
| **回调实现** | ChatExecutionCallback.java | onExecutionComplete() |
| **前端URL分析** | ChatArea.tsx | analyzeUrlsInMessage() |

---

## 📊 实时验证清单

运行以下查询验证数据流完整性：

### 查询 1: 快照是否被保存
```sql
SELECT COUNT(*) as snapshot_count, MAX(created_at) as latest
FROM page_snapshots;
-- 预期：snapshot_count > 0
```

### 查询 2: 对话消息是否完整
```sql
SELECT COUNT(*) as message_count, role, MAX(created_at) as latest
FROM chat_messages
GROUP BY role;
-- 预期：user 和 assistant 都有消息
```

### 查询 3: 执行回调是否工作
```sql
SELECT COUNT(*) as assistant_messages_from_callback
FROM chat_messages
WHERE role = 'assistant' AND run_id IS NOT NULL;
-- 预期：> 0（表示回调消息已添加）
```

### 查询 4: 页面使用统计
```sql
SELECT snapshot_id, usage_count, element_ids
FROM page_snapshot_refs;
-- 预期：有引用记录
```

---

## 🎯 验收标准（简化版）

✅ **所有标准都满足** = 完整链路成功

| 标准 | 验证方法 | 通过标志 |
|------|---------|---------|
| URL 自动检测 | 后端日志 `自动分析页面` | 日志出现 |
| 页面保存 | SQL 查询 page_snapshots | 有新记录 |
| 上下文注入 | DSL 使用真实选择器 | 选择器来自页面快照 |
| 回调工作 | SQL 查询 chat_messages | role='assistant' 且 run_id≠null |
| 对话流畅 | 前端消息显示 | 执行结果出现在对话 |

---

## 🚨 常见问题快速解决

### Q1: 后端启动失败
```
排查：
1. 检查 MySQL 是否运行：mysql -u root -p -e "SELECT 1;"
2. 检查数据库初始化：mysql -u root -p -e "USE test_platform; SELECT COUNT(*) FROM chat_sessions;"
3. 检查 application.yml 数据库配置
```

### Q2: 页面分析返回空
```
排查：
1. URL 是否可访问：curl -I https://example.com
2. Playwright 是否安装正确：mvn dependency:tree | grep playwright
3. 查看详细错误：设置 logging level 为 DEBUG
```

### Q3: LLM 生成失败
```
排查：
1. 检查 ANTHROPIC_AUTH_TOKEN 环境变量
2. 检查 LLM API 是否可访问
3. 查看后端日志中的 LLM 错误
```

### Q4: 回调没有触发
```
排查：
1. 检查 callbackSessionId 是否被正确设置
2. 检查 ExecutionService 日志中的回调调用
3. 检查 ChatExecutionCallback 是否被 Spring 加载
```

---

## 📝 下一步

1. **完成上述快速验证** - 确保整个链路通畅
2. **阅读 `E2E_TEST_GUIDE.md`** - 了解详细的测试步骤
3. **使用 SQL 查询验证** - 确保所有数据都被正确保存
4. **优化和定制** - 根据实际需求调整参数

---

## 💡 提示

- 首次页面分析可能较慢（10-30秒），之后会使用缓存
- 所有 URL 需要在项目的 `allowedDomains` 中
- 对话消息有 20 条的上下文窗口限制（防止 token 超限）
- 快照有 2MB 的大小限制

---

**祝您测试顺利！** 🎉

有问题？查看：
- 详细流程：`E2E_TEST_GUIDE.md`
- 实现状态：`IMPLEMENTATION_STATUS.md`
- 代码位置：本文件中的速查表
