# AI 测试平台完整API文档

## 目录
1. [对话API](#对话api)
2. [页面分析API](#页面分析api)
3. [测试用例保存API](#测试用例保存api)
4. [前端集成指南](#前端集成指南)

---

## 对话API

### 1. 创建对话会话
**请求**
```http
POST /api/chat/sessions
Content-Type: application/json

{
  "projectId": "project-123",
  "title": "登录功能测试",
  "description": "测试用户登录流程"
}
```

**响应** (201 Created)
```json
{
  "id": "session-abc123",
  "projectId": "project-123",
  "title": "登录功能测试",
  "description": "测试用户登录流程",
  "messageCount": 0,
  "createdAt": "2024-02-11T10:00:00"
}
```

---

### 2. 发送消息并获取AI回复 ⭐ **核心功能**
**说明**: 自动检测URL、分析页面、注入页面上下文、生成AI回复

**请求**
```http
POST /api/chat/sessions/{sessionId}/send
Content-Type: application/json

{
  "message": "请测试登录页面 https://example.com/login，用户名和密码都是必填项"
}
```

**响应** (200 OK)
```json
{
  "sessionId": "session-abc123",
  "response": "我已获得登录页面的信息。该页面有以下元素：\n- 用户名输入框 (data-testid=username)\n- 密码输入框 (data-testid=password)\n...",
  "messageId": "msg-xyz789",
  "contextSize": 5,
  "maxContextSize": 20,
  "pageContext": {
    "pageCount": 1,
    "pages": [
      {
        "snapshotId": "snap-123",
        "url": "https://example.com/login",
        "title": "登录页面",
        "elements": [
          {
            "id": "elem_1",
            "type": "input",
            "selector": "data-testid=username",
            "label": "用户名",
            "placeholder": "请输入用户名"
          },
          ...
        ],
        "forms": [...],
        "links": [...]
      }
    ]
  }
}
```

**自动化流程**:
1. ✅ 检测消息中的URL
2. ✅ 自动调用PageAnalysisService分析页面
3. ✅ 保存页面快照到数据库
4. ✅ 在系统提示中注入已分析页面的信息
5. ✅ 调用Claude生成回复
6. ✅ 返回包含pageContext的响应

---

### 3. 从消息中保存DSL为测试用例 ⭐ **核心功能**
**说明**: 从AI生成的DSL创建可执行的测试用例

**请求**
```http
POST /api/chat/messages/{messageId}/save-as-testcase
Content-Type: application/json

{
  "projectId": "project-123",
  "testCaseName": "登录功能测试"
}
```

**响应** (201 Created)
```json
{
  "testCaseId": "tc-abc123",
  "name": "登录功能测试",
  "projectId": "project-123",
  "message": "测试用例已保存"
}
```

**处理逻辑**:
1. 从消息中提取DSL JSON
2. 验证DSL格式
3. 保存为TestCase实体
4. 返回测试用例ID

---

### 4. 批量保存会话中的所有DSL ⭐ **核心功能**
**说明**: 自动从会话中的所有Assistant消息提取DSL并保存为测试用例

**请求**
```http
POST /api/chat/sessions/{sessionId}/auto-save-testcases
Content-Type: application/json

{
  "projectId": "project-123"
}
```

**响应** (200 OK)
```json
{
  "sessionId": "session-abc123",
  "projectId": "project-123",
  "savedCount": 3,
  "testCases": [
    {
      "testCaseId": "tc-1",
      "name": "自动保存用例_1",
      "createdAt": "2024-02-11T10:15:00"
    },
    ...
  ],
  "message": "已保存 3 个测试用例"
}
```

---

### 5. 检查消息是否包含DSL
**请求**
```http
GET /api/chat/messages/{messageId}/has-dsl
```

**响应**
```json
{
  "messageId": "msg-xyz789",
  "hasDsl": true,
  "role": "assistant",
  "message": "消息中包含可保存的 DSL"
}
```

---

### 6. 获取会话的所有消息
**请求**
```http
GET /api/chat/sessions/{sessionId}/messages
```

**响应**
```json
[
  {
    "id": "msg-1",
    "sessionId": "session-123",
    "role": "user",
    "content": "请测试登录页面",
    "dslJson": null,
    "createdAt": "2024-02-11T10:00:00"
  },
  {
    "id": "msg-2",
    "sessionId": "session-123",
    "role": "assistant",
    "content": "我已生成以下测试DSL...",
    "dslJson": "{\"meta\": {...}, \"steps\": [...]}",
    "createdAt": "2024-02-11T10:01:00"
  }
]
```

---

## 页面分析API

### 1. 分析页面 ⭐ **核心功能**
**说明**: 通过URL分析页面，提取元素、表单、链接等

**请求**
```http
POST /api/pages/analyze
Content-Type: application/json

{
  "projectId": "project-123",
  "url": "https://example.com/login",
  "sessionId": "session-abc123"  // 可选，关联到会话
}
```

**响应** (200 OK)
```json
{
  "snapshotId": "snap-abc123",
  "url": "https://example.com/login",
  "title": "登录页面",
  "elementCount": 5,
  "formCount": 1,
  "linkCount": 3,
  "elements": {
    "elements": [
      {
        "id": "elem_1",
        "type": "input",
        "selector": "data-testid=username",
        "label": "用户名",
        "placeholder": "请输入用户名",
        "visible": true,
        "required": true
      },
      ...
    ]
  },
  "forms": {
    "forms": [
      {
        "id": "form_1",
        "name": "login_form",
        "selector": "id=loginForm",
        "method": "post",
        "action": "/login"
      }
    ]
  },
  "links": {
    "links": [
      {
        "id": "link_1",
        "text": "注册",
        "href": "/register",
        "selector": "text=注册"
      }
    ]
  }
}
```

**技术细节**:
- 使用Playwright导航和解析页面
- 自动生成最优选择器（优先级: data-testid > id > name > text > css）
- 提取所有交互元素（input, button, select, textarea, a等）
- URL哈希去重，避免重复分析
- 支持版本管理（is_latest标志）

---

### 2. 获取项目的所有页面快照
**请求**
```http
GET /api/pages?projectId=project-123
```

**响应**
```json
{
  "total": 3,
  "pages": [
    {
      "snapshotId": "snap-1",
      "url": "https://example.com/login",
      "title": "登录页面",
      "version": 1,
      "elementCount": 5,
      "usedCount": 2,
      "lastUsedAt": "2024-02-11T10:30:00",
      "createdAt": "2024-02-11T10:00:00"
    },
    ...
  ]
}
```

---

### 3. 获取会话的页面上下文
**请求**
```http
GET /api/pages/context/{sessionId}
```

**响应**
```json
{
  "pageCount": 2,
  "pages": [
    {
      "snapshotId": "snap-1",
      "url": "https://example.com/login",
      "title": "登录页面",
      "elements": [...],
      "forms": [...],
      "links": [...]
    },
    {
      "snapshotId": "snap-2",
      "url": "https://example.com/dashboard",
      "title": "仪表板",
      "elements": [...],
      ...
    }
  ]
}
```

---

### 4. 获取页面快照详情
**请求**
```http
GET /api/pages/{snapshotId}
```

**响应**
```json
{
  "snapshotId": "snap-abc123",
  "url": "https://example.com/login",
  "title": "登录页面",
  "pageStructure": {...},
  "elements": {...},
  "forms": {...},
  "links": {...},
  "metaInfo": {
    "language": "zh-CN",
    "viewport": {"width": 1920, "height": 1080},
    "hasJavaScript": true,
    "isResponsive": true
  },
  "version": 1,
  "analysisTime": "2024-02-11T10:00:00",
  "usedCount": 5
}
```

---

### 5. 获取页面的所有引用
**请求**
```http
GET /api/pages/{snapshotId}/references
```

**响应**
```json
{
  "snapshotId": "snap-abc123",
  "referenceCount": 3,
  "references": [
    {
      "id": "ref-1",
      "refType": "message",
      "chatMessageId": "msg-xyz",
      "runId": null,
      "testcaseId": null,
      "createdAt": "2024-02-11T10:10:00"
    },
    {
      "id": "ref-2",
      "refType": "run",
      "chatMessageId": null,
      "runId": "run-123",
      "testcaseId": null,
      "createdAt": "2024-02-11T10:20:00"
    }
  ]
}
```

---

## 测试用例保存API

所有测试用例保存操作通过**对话API**进行（见上面的3、4部分）。

### 完整示例：从对话到执行

**步骤1**: 用户发送消息（包含URL）
```bash
curl -X POST http://localhost:8080/api/chat/sessions/session-123/send \
  -H "Content-Type: application/json" \
  -d '{"message":"请测试登录页面 https://example.com/login"}'
```

**步骤2**: 系统自动分析页面、生成回复（包含pageContext）

**步骤3**: 用户保存为测试用例
```bash
curl -X POST http://localhost:8080/api/chat/messages/msg-xyz/save-as-testcase \
  -H "Content-Type: application/json" \
  -d '{"projectId":"project-123","testCaseName":"登录功能测试"}'
```

**步骤4**: 系统返回测试用例ID，可用于执行

---

## 前端集成指南

### 1. 基础使用

```javascript
// 初始化服务
const chatService = new ChatService('http://localhost:8080/api');
const pageService = new PageService('http://localhost:8080/api');

// 创建会话
const session = await chatService.createSession('project-123', '测试会话');

// 发送消息（自动分析URL）
const result = await chatService.sendMessage(
  session.id,
  '请测试登录页面 https://example.com/login'
);

// result 包含：
// - response: AI回复
// - pageContext: 已分析的页面信息
// - messageId: 消息ID

// 保存为测试用例
await chatService.saveDslAsTestCase(
  result.messageId,
  'project-123',
  '登录功能测试'
);
```

### 2. HTML集成

```html
<!-- 包含客户端库 -->
<script src="/js/chat-client.js"></script>

<!-- 创建容器 -->
<div id="chatUI"></div>

<!-- 初始化 -->
<script>
  const ui = new ChatUI('chatUI', 'project-123');
</script>
```

### 3. 页面信息展示

```javascript
// 获取页面上下文
const context = await pageService.getSessionPageContext(sessionId);

// 显示页面列表
context.pages.forEach(page => {
  console.log(`页面: ${page.title}`);
  page.elements.forEach(elem => {
    console.log(`- ${elem.label}: ${elem.selector}`);
  });
});
```

---

## 工作流图

```
┌─────────────────────────────────────────┐
│ 用户在前端输入消息 (含URL)               │
└────────────┬────────────────────────────┘
             │
             ▼
┌─────────────────────────────────────────┐
│ ChatController.sendMessage()            │
│  ├─ ChatContextService.sendMessage()    │
│  │  ├─ 检测URL                         │
│  │  ├─ PageAnalysisService.analyze()   │
│  │  │  └─ Playwright分析页面、保存快照 │
│  │  ├─ 构建系统提示（注入页面信息）     │
│  │  └─ LlmProvider.chatWithLlm()       │
│  └─ 返回响应 + pageContext             │
└────────────┬────────────────────────────┘
             │
             ▼
┌─────────────────────────────────────────┐
│ 前端显示：                              │
│ ✓ AI回复                               │
│ ✓ 已分析页面列表                       │
│ ✓ 可保存为用例按钮                     │
└────────────┬────────────────────────────┘
             │
             ▼
┌─────────────────────────────────────────┐
│ 用户点击"保存为用例"                     │
└────────────┬────────────────────────────┘
             │
             ▼
┌─────────────────────────────────────────┐
│ ChatController.saveAsTestcase()         │
│  ├─ TestCaseSaveService.extract()      │
│  │  └─ 从消息提取DSL JSON             │
│  └─ testCaseMapper.insert()            │
└────────────┬────────────────────────────┘
             │
             ▼
┌─────────────────────────────────────────┐
│ 返回 testCaseId（可用于执行）           │
└─────────────────────────────────────────┘
```

---

## 完整示例代码

### 后端 Java
```java
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    @Autowired
    private ChatContextService chatContextService;

    @Autowired
    private TestCaseSaveService testCaseSaveService;

    // 发送消息
    @PostMapping("/sessions/{sessionId}/send")
    public ResponseEntity<?> sendMessage(@PathVariable String sessionId,
                                         @RequestBody Map<String, String> request) {
        Map<String, Object> result = chatContextService.sendMessage(
            sessionId,
            request.get("message")
        );
        return ResponseEntity.ok(result);
    }

    // 保存为用例
    @PostMapping("/messages/{messageId}/save-as-testcase")
    public ResponseEntity<?> saveAsTestcase(@PathVariable String messageId,
                                            @RequestBody Map<String, String> request) {
        TestCase testCase = testCaseSaveService.extractAndSaveDslFromMessage(
            messageId,
            request.get("projectId"),
            request.get("testCaseName")
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(testCase);
    }
}
```

### 前端 JavaScript
```javascript
const chatService = new ChatService();

// 用户交互
async function onUserInput(sessionId, message) {
    const result = await chatService.sendMessage(sessionId, message);

    // 显示回复
    displayMessage('assistant', result.response);

    // 显示页面信息
    if (result.pageContext.pages.length > 0) {
        displayPages(result.pageContext.pages);
    }

    // 添加保存按钮
    addSaveButton(result.messageId);
}

async function onSaveClick(messageId) {
    const name = prompt('输入用例名称:');
    const result = await chatService.saveDslAsTestCase(messageId, projectId, name);
    alert(`✓ 已保存: ${result.testCaseId}`);
}
```

---

## 错误处理

所有API返回错误时遵循格式：

```json
{
  "error": "具体错误信息",
  "timestamp": "2024-02-11T10:00:00"
}
```

HTTP状态码：
- 200: 成功
- 201: 创建成功
- 400: 请求参数错误
- 404: 资源不存在
- 500: 服务器错误

---

## 总结

这个完整的实现包括：

✅ **页面分析** - 自动Playwright分析，生成最优选择器
✅ **对话集成** - URL自动检测，页面上下文注入
✅ **用例保存** - DSL提取、验证、保存
✅ **前端UI** - 完整的聊天、页面展示、操作界面
✅ **API完整** - 所有必需的REST端点

你现在可以：1️⃣ 通过对话生成测试脚本  2️⃣ 自动分析页面获取真实选择器  3️⃣ 保存为可执行的测试用例  4️⃣ 执行并获取结果
