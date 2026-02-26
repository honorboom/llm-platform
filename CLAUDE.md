# 项目信息 - Claude Code 上下文

## 项目名称
**LLM 测试平台** - AI 驱动的端到端测试自动化平台

## 项目路径
`d:\project\mock_dsp_demo\llm-platform`

## 项目状态
🟢 **正在开发中** | 最后更新：2024年

---

## 核心功能实现状态

### ✅ 已完成 - ChatGPT 式对话系统

**功能描述**: 用户可以与 AI 进行多轮对话，所有消息持久化到数据库，支持页面切换和刷新不丢失历史。

**实现位置**:
- **后端保存**: `src/main/java/com/llm/testplatform/service/ChatContextService.java:57-89` - sendMessage 方法
- **前端发送**: `frontend/src/components/ChatArea.tsx:62-63` - 使用 chatApi.sendMessage()
- **前端加载**: `frontend/src/pages/Chat.tsx:79-105` - useEffect 加载历史消息
- **前端缓存**: `frontend/src/hooks/useSessionManagement.ts:35-45` - localStorage 同步
- **Markdown渲染**: `frontend/src/components/MessageList.tsx:48-94` - ReactMarkdown 组件

**支持的功能**:
- ✅ 消息持久化到 MySQL (chat_sessions + chat_messages 表)
- ✅ 前端 localStorage 缓存，页面切换不丢失对话
- ✅ Markdown 格式渲染（**加粗**、列表、代码块、引用等）
- ✅ 会话创建/删除/重命名
- ✅ Token 限制管理（Claude 200K token 上限）

---

## 最近修改清单（重要！）

### 前端文件修改
| 文件路径 | 修改内容 | 行号 |
|---------|---------|------|
| `frontend/src/components/ChatArea.tsx` | 改用 chatApi.sendMessage() | 62-63 |
| `frontend/src/pages/Chat.tsx` | 添加数据库加载历史消息的 useEffect | 79-105 |
| `frontend/src/components/MessageList.tsx` | 添加 react-markdown 支持 | 1-69 |
| `frontend/src/hooks/useSessionManagement.ts` | 添加 localStorage 双向同步 | 35-45 |
| `frontend/src/api/index.ts` | 更新 Chat API 调用参数 | 125-135 |
| `frontend/package.json` | 添加 react-markdown 依赖 | 18 |

### 后端文件状态（已有，无需修改）
| 文件路径 | 功能 | 关键方法 |
|---------|------|---------|
| `src/main/java/com/llm/testplatform/controller/ChatController.java` | Chat API 控制层 | sendMessage (137-152) |
| `src/main/java/com/llm/testplatform/service/ChatContextService.java` | 对话上下文管理 | sendMessage (57-89) |
| `src/main/java/com/llm/testplatform/service/ChatService.java` | 对话服务层 | addMessage (87-106) |
| `src/main/java/com/llm/testplatform/mapper/ChatMessageMapper.java` | 消息数据访问 | insert, findBySessionId |
| `src/main/resources/init.sql` | 数据库初始化 | chat_sessions, chat_messages 表定义 |

---

## 技术架构

### 后端栈
- **框架**: Spring Boot 3.3 + Java 17
- **ORM**: MyBatis 3.0
- **数据库**: MySQL 8.0
- **LLM**: Anthropic Claude Opus 4.6
- **消息队列**: Redis
- **配置**: application.yml

### 前端栈
- **框架**: React 18.2 + TypeScript 5.3
- **构建**: Vite 5.0
- **UI 组件库**: Ant Design 5.12
- **Markdown 渲染**: react-markdown 9.0 (已安装)
- **HTTP 客户端**: Axios 1.6

---

## 关键数据流

```
┌─────────────────────────────────────────────────────────┐
│ 用户在 Chat 页面输入消息                                   │
└──────────────────┬──────────────────────────────────────┘
                   ↓
        ChatArea.handleSendMessage()
                   ↓
        chatApi.sendMessage(sessionId, text)
                   ↓
   POST /api/chat/sessions/{sessionId}/send
                   ↓
      ChatController.sendMessage()
                   ↓
    ChatContextService.sendMessage()
    ├─ 保存用户消息到 chat_messages 表
    ├─ 构建上下文（最近 20 条消息）
    ├─ 调用 Claude Opus 4.6 API
    ├─ 保存 AI 回复到 chat_messages 表
    └─ 检查 Token 使用情况，清理过期消息
                   ↓
         返回 { response, messageId, contextSize }
                   ↓
      前端显示 AI 回复（markdown 格式）
                   ↓
   updateMessages() 更新 React State
                   ↓
     useEffect 自动同步到 localStorage
                   ↓
    ✅ 消息同时保存到数据库和本地缓存
```

---

## 数据库表

### chat_sessions
```sql
id (VARCHAR 36)              -- 会话 UUID
project_id (VARCHAR 36)      -- 关联项目
title (VARCHAR 255)          -- 会话标题
description (TEXT)           -- 会话描述
message_count (INT)          -- 消息计数
last_message_at (TIMESTAMP)  -- 最后消息时间
created_at, updated_at       -- 时间戳
```

### chat_messages
```sql
id (VARCHAR 36)              -- 消息 UUID
session_id (VARCHAR 36)      -- 关联会话（外键）
role (VARCHAR 50)            -- 'user' 或 'assistant'
content (LONGTEXT)           -- 消息内容（支持 markdown）
dsl_json (JSON)              -- 生成的测试 DSL（可选）
run_id (VARCHAR 36)          -- 关联的运行 ID（可选）
testcase_id (VARCHAR 36)     -- 关联的测试用例 ID（可选）
created_at (TIMESTAMP)       -- 创建时间
```

---

## 前端组件树

```
pages/Chat.tsx (主页面)
├─ 项目选择器 (Select)
├─ 测试模板按钮组
├─ 侧边栏 (chat-sidebar)
│  └─ SessionList.tsx (会话列表)
│     ├─ 新建会话按钮 → handleCreateSession()
│     ├─ 会话列表项
│     │  ├─ 编辑标题 → handleRenameSession()
│     │  └─ 删除会话 → handleDeleteSession()
│     └─ 折叠/展开按钮
│
└─ 主聊天区域 (chat-main)
   └─ ChatArea.tsx (聊天区域)
      ├─ MessageList.tsx (消息列表)
      │  └─ 消息项
      │     ├─ ReactMarkdown (AI 消息)
      │     └─ RunCard (测试卡片)
      │
      └─ InputBox.tsx (输入框)
         └─ 发送按钮 → handleSendMessage()
```

---

## API 端点

### Chat 相关端点
| 方法 | 端点 | 功能 | 调用位置 |
|------|------|------|---------|
| POST | `/api/chat/sessions` | 创建新会话 | Chat.tsx:89 |
| GET | `/api/chat/sessions` | 获取所有会话 | useSessionManagement.ts |
| GET | `/api/chat/sessions/{id}/messages` | 获取历史消息 | Chat.tsx:85 |
| POST | `/api/chat/sessions/{id}/send` | 发送消息+AI回复 | ChatArea.tsx:62 |
| PUT | `/api/chat/sessions/{id}` | 更新会话信息 | Chat.tsx:116 |
| DELETE | `/api/chat/sessions/{id}` | 删除会话 | Chat.tsx:104 |

### 响应格式示例

**POST /api/chat/sessions/{sessionId}/send**
```json
{
  "sessionId": "session-xxx",
  "response": "AI 的回复内容（支持 markdown）",
  "messageId": "msg-xxx",
  "contextSize": 5,
  "maxContextSize": 20
}
```

---

## localStorage 数据结构

前端使用两个 localStorage 键：

### `chat-sessions`
```json
[
  {
    "id": "session-1707123456789",
    "title": "对话 1",
    "messages": [
      {
        "id": "msg-xxx",
        "role": "user",
        "content": "用户消息",
        "timestamp": 1707123456789
      },
      {
        "id": "msg-yyy",
        "role": "assistant",
        "content": "**AI 回复**（支持 markdown）",
        "timestamp": 1707123457890
      }
    ],
    "createdAt": 1707123456789,
    "updatedAt": 1707123457890
  }
]
```

### `active-session-id`
```
"session-1707123456789"
```

---

## 启动和验证

### 1. 初始化数据库
```bash
cd d:\project\mock_dsp_demo\llm-platform
mysql -h localhost -u root -p < src/main/resources/init.sql
# 输入密码，数据库应创建 chat_sessions 和 chat_messages 表
```

### 2. 启动后端
```bash
# 使用 IDE 或命令行
mvn spring-boot:run
# 后端应在 http://localhost:8081 启动
```

### 3. 安装前端依赖
```bash
cd frontend
npm install  # 会安装 react-markdown
```

### 4. 启动前端
```bash
npm run dev
# 前端应在 http://localhost:5173 启动
```

### 5. 功能验证清单

**基础对话流程**:
- [ ] 打开 Chat 页面
- [ ] 选择测试项目
- [ ] 点击"新对话"创建会话
- [ ] 输入消息（如 "你好"）
- [ ] 收到 AI 回复（支持 markdown）
- [ ] 验证消息出现在 MessageList 中

**持久化验证**:
- [ ] 刷新页面 → 对话历史仍在 ✓
- [ ] 切换到其他菜单再返回 → 对话历史仍在 ✓
- [ ] 关闭浏览器重新打开 → 从 localStorage 恢复 ✓
- [ ] 查看浏览器 DevTools → Application → LocalStorage 中有 chat-sessions 和 active-session-id

**数据库验证**:
- [ ] 查询数据库 chat_messages 表
- [ ] 确认用户和 AI 消息都被保存
- [ ] 验证 content 字段包含 markdown 格式

---

## 常见问题排查

### Q1: 消息不保存到数据库
**原因**: 数据库未初始化或连接失败
**排查**:
1. 确认运行了 `mysql < init.sql`
2. 确认 application.yml 中数据库配置正确
3. 查看后端日志是否有 SQL 错误
4. 确认 chat_messages 和 chat_sessions 表存在

### Q2: 页面切换消息丢失
**原因**: localStorage 同步未正确实现
**排查**:
1. 打开浏览器 DevTools → Application → LocalStorage
2. 检查是否存在 `chat-sessions` 和 `active-session-id`
3. 检查 useSessionManagement.ts 的 useEffect 是否执行
4. 检查浏览器是否禁用了 localStorage

### Q3: Markdown 不显示（显示 ** 星号）
**原因**: react-markdown 未安装或未正确导入
**排查**:
1. 运行 `npm install react-markdown`
2. 检查 MessageList.tsx 第 4 行是否导入了 ReactMarkdown
3. 检查消息内容是否包含 markdown 格式
4. 查看浏览器控制台是否有错误

### Q4: 切换会话消息错乱
**原因**: 消息加载逻辑未正确实现
**排查**:
1. 检查 Chat.tsx 的 useEffect 依赖项 (activeSessionId)
2. 检查 updateMessages() 是否正确更新状态
3. 查看网络请求是否返回正确的消息

---

## 待实现功能

- [ ] **会话列表初始化**: 应用启动时从数据库加载所有会话（而不是空列表）
- [ ] **消息编辑**: 支持编辑已发送的消息
- [ ] **消息删除**: 支持删除单条消息
- [ ] **会话搜索**: 按标题或内容搜索会话
- [ ] **对话导出**: 导出为 PDF 或 Markdown
- [ ] **虚拟滚动**: 大量历史消息时的性能优化
- [ ] **分页加载**: 防止一次加载过多消息
- [ ] **实时同步**: 使用 WebSocket 支持多客户端实时同步

---

## 关键概念

### Token 管理
- Claude Opus 4.6 最大 200,000 tokens
- 保留 40,000 tokens 用于输出
- 可用于历史消息：160,000 tokens
- 上下文窗口：20 条消息（防止超限）
- 当消息数超过 40 条时，自动删除最早的消息

### localStorage vs 数据库
```
Scenario 1: 刷新页面
localStorage 中有数据 → 立即显示
↓
Chat.tsx useEffect 从数据库重新加载 → 覆盖 localStorage
↓ Result: 显示完整历史（从数据库）

Scenario 2: 切换菜单再返回
Chat 组件卸载 → localStorage 中数据保留
↓
返回 Chat 页面 → 从 localStorage 恢复数据
↓ Result: 快速显示，然后从数据库加载（如果需要）
```

---

## 开发建议

### 添加新功能时
1. 先在后端 ChatController 中添加新端点
2. 再在前端 api/index.ts 中添加 API 调用
3. 最后在 React 组件中集成

### 修改数据流时
1. 确保数据同时保存到数据库和 localStorage
2. 测试所有路径：创建、编辑、删除
3. 验证持久化：刷新页面、切换菜单、关闭重新打开

### 测试 markdown 时
使用以下格式：
```markdown
**加粗** *斜体* `代码`
# 标题
- 列表项 1
- 列表项 2
> 引用文本
```

---

## 项目文件导航

| 用途 | 文件路径 |
|------|---------|
| 项目配置 | `application.yml` |
| 数据库初始化 | `src/main/resources/init.sql` |
| Chat 主页面 | `frontend/src/pages/Chat.tsx` |
| 消息列表（Markdown渲染） | `frontend/src/components/MessageList.tsx` |
| 聊天区域（发送消息） | `frontend/src/components/ChatArea.tsx` |
| 会话管理钩子 | `frontend/src/hooks/useSessionManagement.ts` |
| API 调用封装 | `frontend/src/api/index.ts` |
| 前端依赖 | `frontend/package.json` |
| 后端依赖 | `pom.xml` |
| 详细实现文档 | `PROJECT_IMPLEMENTATION.md` |

---

## 快速命令参考

```bash
# 初始化数据库
mysql -h localhost -u root -p < src/main/resources/init.sql

# 后端启动
mvn spring-boot:run

# 前端启动
cd frontend && npm install && npm run dev

# 查看 LocalStorage
# 打开浏览器 DevTools → Application → LocalStorage → http://localhost:5173

# 查询数据库消息
mysql> SELECT id, role, content, created_at FROM chat_messages ORDER BY created_at DESC LIMIT 10;
```

---

**最后更新**: 2024年
**下一步**: 实现会话列表初始化和消息搜索功能
