# LLM 测试平台 - 前端项目

这是一个基于 React 18 + TypeScript + Ant Design 的前端项目，为 LLM 驱动的端到端测试平台提供用户界面。

## 项目特性

### 1. ChatGPT 风格的对话页面
- 支持多会话管理，每个会话独立存储聊天记录
- 左侧可折叠会话列表，支持创建、重命名、删除会话
- 右侧主聊天区域，包含消息列表和输入框
- 自动保存对话到浏览器本地存储

### 2. 测试执行集成
- 支持从聊天中触发测试执行
- 实时显示测试运行状态（QUEUED/RUNNING/DONE/ERROR）
- 展示测试结果（PASS/FAIL）和耗时统计
- 显示失败步骤摘要
- 快捷访问工件（执行链、截图、网络请求、API Dump）

### 3. 流式输出与会话管理
- 轮询获取运行状态更新
- 智能识别运行相关的命令
- 完整的会话生命周期管理
- 浏览器本地持久化存储

## 项目结构

```
frontend/
├── src/
│   ├── api/                # API 客户端
│   │   └── index.ts
│   ├── components/         # React 组件
│   │   ├── RunCard.tsx      # 测试运行卡片
│   │   ├── MessageList.tsx  # 消息列表
│   │   ├── InputBox.tsx     # 输入框
│   │   ├── SessionList.tsx  # 会话列表
│   │   ├── ChatArea.tsx     # 聊天区域
│   │   └── index.ts
│   ├── hooks/              # React Hooks
│   │   └── useSessionManagement.ts
│   ├── layout/             # 布局组件
│   │   └── Layout.tsx
│   ├── pages/              # 页面组件
│   │   ├── Chat.tsx        # Chat 页面
│   │   └── index.ts
│   ├── types/              # TypeScript 类型定义
│   │   └── index.ts
│   ├── App.tsx             # 主应用组件
│   ├── App.css
│   ├── index.css
│   └── main.tsx            # 应用入口
├── index.html
├── package.json
├── tsconfig.json
├── vite.config.ts
└── .gitignore
```

## 安装与运行

### 前置条件
- Node.js >= 18
- npm 或 yarn

### 安装依赖
```bash
cd frontend
npm install
```

### 开发模式
```bash
npm run dev
```

### 构建生产版本
```bash
npm run build
```

### 类型检查
```bash
npm run type-check
```

## 核心功能说明

### Chat 页面 (/chat)
- 左侧会话列表面板（宽 280px，支持折叠）
- 右侧聊天主区域
  - 消息列表：显示用户消息和助手回复
  - 运行卡片：嵌入在助手消息中，显示测试执行结果
  - 输入框：支持多行输入，Enter 发送，Shift+Enter 换行

### 左侧菜单栏
- Dashboard（占位符）
- Projects（项目管理，占位符）
- TestCases（测试用例，占位符）
- Runs（测试运行，占位符）
- Chat（聊天，已实现）

## 主要组件

### RunCard
显示测试运行的执行结果，包含：
- 运行状态和结果
- 执行耗时
- 失败步骤摘要
- 工件快捷入口

### MessageList
显示聊天消息列表：
- 用户消息：右对齐，蓝色背景
- 助手消息：左对齐，灰色背景
- 支持嵌入运行卡片

### InputBox
提供消息输入界面：
- 多行文本区域
- 字符计数
- 发送按钮状态管理

### SessionList
管理聊天会话：
- 会话列表显示
- 新建会话
- 重命名会话
- 删除会话
