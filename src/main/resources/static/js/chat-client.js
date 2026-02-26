/**
 * AI测试平台前端集成指南
 * 用于展示如何集成页面分析、对话、DSL保存等功能
 */

// ============ 1. 对话服务接口 ============

class ChatService {
    constructor(baseUrl = '/api') {
        this.baseUrl = baseUrl;
    }

    /**
     * 创建新的对话会话
     */
    async createSession(projectId, title, description) {
        const response = await fetch(`${this.baseUrl}/chat/sessions`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ projectId, title, description })
        });
        if (!response.ok) throw new Error('创建会话失败');
        return response.json();
    }

    /**
     * 发送消息并获取AI回复（自动分析URL、注入页面信息）
     */
    async sendMessage(sessionId, message) {
        const response = await fetch(`${this.baseUrl}/chat/sessions/${sessionId}/send`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ message })
        });
        if (!response.ok) throw new Error('发送消息失败');
        const result = await response.json();

        // result 包含：
        // - response: AI回复
        // - pageContext: 已分析的页面信息
        // - messageId: 消息ID
        return result;
    }

    /**
     * 从消息中提取DSL并保存为测试用例
     */
    async saveDslAsTestCase(messageId, projectId, testCaseName) {
        const response = await fetch(`${this.baseUrl}/chat/messages/${messageId}/save-as-testcase`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ projectId, testCaseName })
        });
        if (!response.ok) throw new Error('保存测试用例失败');
        return response.json();
    }

    /**
     * 从整个会话中自动提取所有DSL并保存为测试用例
     */
    async autoSaveTestcases(sessionId, projectId) {
        const response = await fetch(`${this.baseUrl}/chat/sessions/${sessionId}/auto-save-testcases`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ projectId })
        });
        if (!response.ok) throw new Error('自动保存测试用例失败');
        return response.json();
    }

    /**
     * 检查消息是否包含可保存的DSL
     */
    async checkMessageHasDsl(messageId) {
        const response = await fetch(`${this.baseUrl}/chat/messages/${messageId}/has-dsl`);
        if (!response.ok) throw new Error('检查DSL失败');
        return response.json();
    }

    /**
     * 获取会话的消息列表
     */
    async getMessages(sessionId) {
        const response = await fetch(`${this.baseUrl}/chat/sessions/${sessionId}/messages`);
        if (!response.ok) throw new Error('获取消息失败');
        return response.json();
    }
}

// ============ 2. 页面分析服务接口 ============

class PageService {
    constructor(baseUrl = '/api') {
        this.baseUrl = baseUrl;
    }

    /**
     * 分析页面
     */
    async analyzePage(projectId, url, sessionId) {
        const response = await fetch(`${this.baseUrl}/pages/analyze`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ projectId, url, sessionId })
        });
        if (!response.ok) throw new Error('页面分析失败');
        return response.json();
    }

    /**
     * 获取项目的所有页面快照
     */
    async getPages(projectId) {
        const response = await fetch(`${this.baseUrl}/pages?projectId=${projectId}`);
        if (!response.ok) throw new Error('获取页面列表失败');
        return response.json();
    }

    /**
     * 获取会话的页面上下文
     */
    async getSessionPageContext(sessionId) {
        const response = await fetch(`${this.baseUrl}/pages/context/${sessionId}`);
        if (!response.ok) throw new Error('获取页面上下文失败');
        return response.json();
    }

    /**
     * 获取页面详情
     */
    async getPageDetails(snapshotId) {
        const response = await fetch(`${this.baseUrl}/pages/${snapshotId}`);
        if (!response.ok) throw new Error('获取页面详情失败');
        return response.json();
    }

    /**
     * 获取页面的所有引用
     */
    async getPageReferences(snapshotId) {
        const response = await fetch(`${this.baseUrl}/pages/${snapshotId}/references`);
        if (!response.ok) throw new Error('获取页面引用失败');
        return response.json();
    }
}

// ============ 3. UI组件示例 ============

class ChatUI {
    constructor(containerId, projectId) {
        this.container = document.getElementById(containerId);
        this.projectId = projectId;
        this.sessionId = null;
        this.chatService = new ChatService();
        this.pageService = new PageService();
        this.messages = [];

        this.init();
    }

    async init() {
        // 创建会话
        const session = await this.chatService.createSession(this.projectId, '测试对话', '新的测试对话');
        this.sessionId = session.id;

        // 构建UI
        this.buildUI();
    }

    buildUI() {
        this.container.innerHTML = `
            <div class="chat-container">
                <!-- 消息显示区域 -->
                <div class="messages-area" id="messagesArea"></div>

                <!-- 页面信息显示区域 -->
                <div class="pages-info" id="pagesInfo" style="display:none;">
                    <h4>已分析的页面</h4>
                    <div id="pagesList"></div>
                </div>

                <!-- 输入区域 -->
                <div class="input-area">
                    <input type="text" id="messageInput" placeholder="输入消息或URL（会自动分析）" />
                    <button id="sendBtn">发送</button>
                    <button id="autoSaveBtn">批量保存用例</button>
                </div>
            </div>
        `;

        // 事件绑定
        document.getElementById('sendBtn').addEventListener('click', () => this.sendMessage());
        document.getElementById('messageInput').addEventListener('keypress', (e) => {
            if (e.key === 'Enter') this.sendMessage();
        });
        document.getElementById('autoSaveBtn').addEventListener('click', () => this.autoSaveTestcases());
    }

    async sendMessage() {
        const input = document.getElementById('messageInput');
        const message = input.value.trim();

        if (!message) return;

        // 显示用户消息
        this.addMessageToUI('user', message);
        input.value = '';

        try {
            // 发送消息
            const result = await this.chatService.sendMessage(this.sessionId, message);

            // 显示AI回复
            this.addMessageToUI('assistant', result.response, result.messageId);

            // 显示已分析的页面信息
            if (result.pageContext && result.pageContext.pages.length > 0) {
                this.displayPageContext(result.pageContext);
            }

        } catch (error) {
            this.addMessageToUI('error', '错误: ' + error.message);
        }
    }

    addMessageToUI(role, content, messageId = null) {
        const messagesArea = document.getElementById('messagesArea');
        const msgEl = document.createElement('div');
        msgEl.className = `message ${role}`;
        msgEl.dataset.messageId = messageId;

        let html = `<div class="message-content">${this.escapeHtml(content)}</div>`;

        // 为Assistant消息添加"保存为用例"按钮
        if (role === 'assistant' && messageId) {
            html += `
                <div class="message-actions">
                    <button onclick="chatUI.saveAsTestcase('${messageId}')">保存为用例</button>
                    <button onclick="chatUI.checkDsl('${messageId}')">检查DSL</button>
                </div>
            `;
        }

        msgEl.innerHTML = html;
        messagesArea.appendChild(msgEl);
        messagesArea.scrollTop = messagesArea.scrollHeight;

        this.messages.push({ role, content, messageId });
    }

    displayPageContext(pageContext) {
        const pagesInfo = document.getElementById('pagesInfo');
        const pagesList = document.getElementById('pagesList');

        if (pageContext.pages.length === 0) return;

        pagesInfo.style.display = 'block';
        pagesList.innerHTML = pageContext.pages.map(page => `
            <div class="page-item">
                <h5>${page.title}</h5>
                <p>URL: <code>${page.url}</code></p>
                <details>
                    <summary>交互元素 (${page.elements ? page.elements.length : 0})</summary>
                    <ul>
                        ${page.elements ? page.elements.map(elem =>
                            `<li><strong>${elem.label || elem.type}</strong>: <code>${elem.selector}</code></li>`
                        ).join('') : ''}
                    </ul>
                </details>
            </div>
        `).join('');
    }

    async saveAsTestcase(messageId) {
        const testCaseName = prompt('输入测试用例名称:');
        if (!testCaseName) return;

        try {
            const result = await this.chatService.saveDslAsTestCase(messageId, this.projectId, testCaseName);
            alert(`✓ 测试用例已保存: ${result.name}`);
        } catch (error) {
            alert('✗ 保存失败: ' + error.message);
        }
    }

    async checkDsl(messageId) {
        try {
            const result = await this.chatService.checkMessageHasDsl(messageId);
            alert(result.message);
        } catch (error) {
            alert('检查失败: ' + error.message);
        }
    }

    async autoSaveTestcases() {
        try {
            const result = await this.chatService.autoSaveTestcases(this.sessionId, this.projectId);
            alert(`✓ 已保存 ${result.savedCount} 个测试用例`);
        } catch (error) {
            alert('✗ 保存失败: ' + error.message);
        }
    }

    escapeHtml(text) {
        const map = {
            '&': '&amp;',
            '<': '&lt;',
            '>': '&gt;',
            '"': '&quot;',
            "'": '&#039;'
        };
        return text.replace(/[&<>"']/g, m => map[m]);
    }
}

// ============ 4. HTML页面示例 ============
/*
<!DOCTYPE html>
<html>
<head>
    <title>AI 测试平台</title>
    <style>
        body { font-family: Arial, sans-serif; margin: 0; padding: 20px; }
        .chat-container { max-width: 900px; margin: 0 auto; }
        .messages-area {
            border: 1px solid #ddd;
            height: 400px;
            overflow-y: auto;
            padding: 10px;
            margin-bottom: 10px;
            background: #f9f9f9;
        }
        .message {
            margin: 10px 0;
            padding: 10px;
            border-radius: 5px;
        }
        .message.user {
            background: #e3f2fd;
            text-align: right;
        }
        .message.assistant {
            background: #f5f5f5;
        }
        .message.error {
            background: #ffebee;
            color: #c62828;
        }
        .message-actions {
            margin-top: 5px;
        }
        .message-actions button {
            background: #2196F3;
            color: white;
            border: none;
            padding: 5px 10px;
            margin-right: 5px;
            border-radius: 3px;
            cursor: pointer;
        }
        .input-area {
            display: flex;
            gap: 10px;
        }
        input[type="text"] {
            flex: 1;
            padding: 10px;
            border: 1px solid #ddd;
            border-radius: 5px;
        }
        button {
            padding: 10px 20px;
            background: #2196F3;
            color: white;
            border: none;
            border-radius: 5px;
            cursor: pointer;
        }
        .pages-info {
            background: #fff3e0;
            padding: 15px;
            border-radius: 5px;
            margin: 15px 0;
        }
        .page-item {
            background: white;
            padding: 10px;
            margin: 10px 0;
            border-radius: 3px;
            border-left: 3px solid #2196F3;
        }
        code {
            background: #f5f5f5;
            padding: 2px 5px;
            border-radius: 3px;
        }
        details { margin-top: 10px; }
    </style>
</head>
<body>
    <h1>AI 测试平台 - 对话界面</h1>
    <div id="chatUI"></div>

    <script src="chat-client.js"></script>
    <script>
        // 初始化聊天UI
        const chatUI = new ChatUI('chatUI', 'project-123');
    </script>
</body>
</html>
*/

// 导出以供使用
if (typeof module !== 'undefined' && module.exports) {
    module.exports = { ChatService, PageService, ChatUI };
}
