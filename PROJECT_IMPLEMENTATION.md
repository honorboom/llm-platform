# LLM 测试平台 - 项目实现总结

## 项目概述
这是一个基于 Spring Boot 3 + React 18 的 **LLM 驱动的端到端测试自动化平台**，支持用户与 AI 进行多轮对话生成测试用例和执行自动化测试。

**项目位置**: `d:\project\mock_dsp_demo\llm-platform`

---

## 核心功能实现进度

### ✅ 已完成功能

#### 1. **对话历史完整保存和显示（ChatGPT式）**

**状态**: ✅ 完成

**实现细节**:
- **后端保存**: ChatController → ChatContextService → MySQL 数据库
- **前端加载**: 切换会话时自动从数据库加载完整历史
- **本地缓存**: localStorage 持久化，防止页面切换丢失
- **Markdown 渲染**: AI 回复支持 markdown 格式（加粗、列表、代码块等）

**关键文件修改**:
```
后端:
- src/main/java/com/llm/testplatform/controller/ChatController.java (已有)
- src/main/java/com/llm/testplatform/service/ChatService.java (已有)
- src/main/java/com/llm/testplatform/service/ChatContextService.java (已有)
- src/main/java/com/llm/testplatform/mapper/ChatMessageMapper.java (已有)
- src/main/java/com/llm/testplatform/mapper/ChatSessionMapper.java (已有)
- src/main/resources/init.sql (包含 chat_sessions 和 chat_messages 表定义)

前端:
- frontend/src/components/ChatArea.tsx ✏️ 已修改：改用 chatApi.sendMessage() 而不是 llmApi.chat()
- frontend/src/pages/Chat.tsx ✏️ 已修改：添加数据库加载历史消息的 useEffect
- frontend/src/components/MessageList.tsx ✏️ 已修改：添加 react-markdown 支持
- frontend/src/hooks/useSessionManagement.ts ✏️ 已修改：添加 localStorage 双向同步
- frontend/src/api/index.ts ✏️ 已修改：更新 Chat API 调用参数
- frontend/package.json ✏️ 已修改：添加 react-markdown 依赖
```

**数据流**:
```
用户输入消息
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
  ├─ 调用 LLM API (Claude Opus 4.6)
  ├─ 保存 AI 回复到 chat_messages 表
  └─ 返回回复给前端
  ↓
前端显示 AI 回复，并同步到 localStorage
  ↓
切换页面再返回 → 从 localStorage 恢复数据
  ↓
刷新页面 → 从数据库重新加载完整历史
```

**测试方式**:
1. 在 Chat 页面创建新对话
2. 发送消息并获得 AI 回复
3. 验证消息保存到 MySQL (chat_messages 表)
4. 切换到其他菜单页面再返回，对话历史仍在 ✓
5. 刷新页面，对话历史仍然显示 ✓
6. 验证 markdown 格式的消息（加粗、列表等）正确显示 ✓

---

### ⚠️ 待完成功能

#### 1. **会话列表与数据库同步**
- [ ] 实现会话列表从数据库初始加载
- [ ] 实现会话创建时同步到数据库（已部分实现）
- [ ] 实现会话删除时同步到数据库（已部分实现）
- [ ] 实现会话重命名时同步到数据库（已部分实现）

#### 2. **高级功能**
- [ ] 对话导出 (PDF/JSON)
- [ ] 对话搜索和过滤
- [ ] 对话分享功能
- [ ] 用户权限管理

---

## 数据库表结构

### chat_sessions 表
```sql
CREATE TABLE chat_sessions (
  id VARCHAR(36) PRIMARY KEY,              -- UUID
  project_id VARCHAR(36) NOT NULL,         -- 项目 ID
  title VARCHAR(255),                      -- 会话标题
  description TEXT,                        -- 会话描述
  message_count INT DEFAULT 0,             -- 消息总数
  last_message_at TIMESTAMP NULL,          -- 最后消息时间
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_chatsession_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
)
```

### chat_messages 表
```sql
CREATE TABLE chat_messages (
  id VARCHAR(36) PRIMARY KEY,              -- UUID
  session_id VARCHAR(36) NOT NULL,         -- 会话 ID
  role VARCHAR(50) NOT NULL,               -- 'user' 或 'assistant'
  content LONGTEXT NOT NULL,               -- 消息内容（支持 markdown）
  dsl_json JSON,                           -- 生成的 DSL JSON（可选）
  run_id VARCHAR(36),                      -- 关联的运行 ID
  testcase_id VARCHAR(36),                 -- 关联的测试用例 ID
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_chatmessage_session FOREIGN KEY (session_id) REFERENCES chat_sessions(id) ON DELETE CASCADE
)
```

---

## API 端点总结

### Chat 相关端点（已实现）

| 方法 | 端点 | 功能 | 状态 |
|------|------|------|------|
| POST | `/api/chat/sessions` | 创建新会话 | ✅ |
| GET | `/api/chat/sessions` | 获取所有会话 | ✅ |
| GET | `/api/chat/sessions/{sessionId}` | 获取会话详情 | ✅ |
| GET | `/api/chat/sessions/{sessionId}/messages` | 获取会话的所有消息 | ✅ |
| POST | `/api/chat/sessions/{sessionId}/send` | 发送消息并获取 AI 回复 | ✅ |
| PUT | `/api/chat/sessions/{sessionId}` | 更新会话标题 | ✅ |
| DELETE | `/api/chat/sessions/{sessionId}` | 删除会话（级联删除消息） | ✅ |
| DELETE | `/api/chat/sessions/{sessionId}/messages` | 清空会话所有消息 | ✅ |

### Token 限制

- **Claude Opus 4.6** 最大 200,000 tokens
- 保留 40,000 tokens 用于输出
- 实际可用于历史消息：160,000 tokens
- 上下文窗口大小：20 条消息（防止 token 超限）

---

## 前端组件架构

```
src/
├── pages/
│   └── Chat.tsx                 # 主对话页面
│       ├─ 加载项目列表
│       ├─ 加载会话列表（从数据库）
│       ├─ 加载历史消息（从数据库）
│       ├─ 管理活跃会话切换
│       └─ localStorage 同步
│
├── components/
│   ├── ChatArea.tsx            # 聊天主区域
│   │   ├─ 处理消息发送
│   │   ├─ 调用 chatApi.sendMessage()
│   │   └─ 处理"运行"命令
│   │
│   ├── MessageList.tsx         # 消息列表显示
│   │   ├─ 支持 markdown 渲染（react-markdown）
│   │   ├─ 区分用户/AI 消息样式
│   │   └─ 自动滚动到最新消息
│   │
│   ├── InputBox.tsx            # 输入框
│   ├── SessionList.tsx         # 会话列表（侧边栏）
│   └── RunCard.tsx             # 测试运行卡片
│
├── hooks/
│   └── useSessionManagement.ts # 会话管理钩子
│       ├─ 状态：sessions, activeSessionId
│       ├─ 方法：createSession, deleteSession, renameSession, updateMessages
│       └─ localStorage 自动同步（useEffect）
│
└── api/
    └── index.ts                # API 调用
        └── chatApi: {
              getSessions(),
              createSession(name, projectId),
              sendMessage(sessionId, content),
              getMessages(sessionId),
              updateSession(sessionId, data),
              deleteSession(sessionId)
            }
```

---

## 关键实现细节

### 1. 消息持久化三层架构

```
React State (内存)
  ↕ (useEffect 同步)
localStorage (浏览器本地存储)
  ↕ (API 调用同步)
MySQL 数据库
```

### 2. Markdown 渲染

使用 `react-markdown` 库，为 AI 回复渲染以下格式：
- **加粗**: `**文本**`
- *斜体*: `*文本*`
- 标题: `# 标题`
- 列表: `- 项目` 或 `1. 项目`
- 代码: `` `code` `` 或 ```code```
- 引用: `> 引用文本`

### 3. Session 管理

前端使用 React Context (via useSessionManagement hook) 管理会话：
- 启动时从 localStorage 加载
- 每次修改自动保存到 localStorage
- 选择不同会话时从数据库加载该会话的消息

---

## 启动和测试步骤

### 1. 数据库初始化
```bash
# 执行初始化脚本
mysql -h localhost -u root -p < src/main/resources/init.sql
```

### 2. 后端启动
```bash
# 确保 application.yml 配置正确
mvn spring-boot:run
# 或使用 IDE 直接运行 LlmPlatformApplication
```

### 3. 前端依赖安装
```bash
cd frontend
npm install  # 注意：需要安装新的 react-markdown 依赖
```

### 4. 前端启动
```bash
npm run dev
```

### 5. 功能验证

**基础对话流程**:
1. 打开 http://localhost:5173
2. 选择测试项目
3. 点击"新对话"创建会话
4. 在输入框输入消息（如 "你好"）
5. 点击发送
6. 验证 AI 回复显示（支持 markdown 格式）
7. 验证消息保存到数据库

**持久化验证**:
1. 刷新页面 → 对话历史仍在 ✓
2. 切换到其他菜单再返回 → 对话历史仍在 ✓
3. 关闭浏览器重新打开 → 对话历史仍在 ✓

---

## 已知限制

1. **初始会话加载**: 当前每次打开应用都创建默认会话，需要实现从数据库加载历史会话列表
2. **离线支持**: 当前依赖网络连接和数据库，不支持完全离线模式
3. **并发编辑**: 不支持多客户端同时编辑同一会话（可通过 WebSocket 改进）
4. **大文件处理**: 消息内容使用 LONGTEXT，理论上无限制，但前端渲染性能可能受限

---

## 下一步改进方向

1. **会话列表初始化**: 从数据库加载用户的所有历史会话
2. **消息刷新优化**: 避免重复加载已有消息，只加载新消息
3. **实时同步**: 使用 WebSocket 实现多客户端实时同步
4. **性能优化**:
   - 消息列表虚拟滚动（大量历史消息时）
   - 分页加载消息
   - 数据库查询优化（添加索引）
5. **高级功能**:
   - 对话导出（PDF、Markdown）
   - 消息搜索
   - 会话标签和分类
   - 消息编辑和删除

---

## 技术栈

**后端**:
- Java 17 + Spring Boot 3.3
- MyBatis 3.0
- MySQL 8.0
- Anthropic Claude API (Opus 4.6)
- Redis (队列)

**前端**:
- React 18.2
- TypeScript 5.3
- Vite 5.0
- Ant Design 5.12
- react-markdown 9.0
- Axios 1.6

---

## 关键文件对照

| 用途 | 文件路径 |
|------|---------|
| 后端启动类 | `src/main/java/com/llm/testplatform/LlmPlatformApplication.java` |
| 对话 API | `src/main/java/com/llm/testplatform/controller/ChatController.java` |
| 对话服务 | `src/main/java/com/llm/testplatform/service/ChatService.java` |
| 对话上下文 | `src/main/java/com/llm/testplatform/service/ChatContextService.java` |
| 数据库初始化 | `src/main/resources/init.sql` |
| 前端主页面 | `frontend/src/pages/Chat.tsx` |
| 消息列表 | `frontend/src/components/MessageList.tsx` |
| 会话管理 | `frontend/src/hooks/useSessionManagement.ts` |
| API 调用 | `frontend/src/api/index.ts` |

---

## 联系方式

如有问题或需要继续开发，请参考以上实现总结。所有修改都已在代码中标记了 `✏️ 已修改`。
