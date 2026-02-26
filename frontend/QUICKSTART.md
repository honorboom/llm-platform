# 快速启动指南

## 项目概述

这是 LLM 驱动的端到端测试平台的前端项目，使用 React 18 + TypeScript + Ant Design 开发。

## 快速开始

### 1. 安装依赖
```bash
cd frontend
npm install
```

如果 npm install 出现问题，可以尝试：
```bash
npm install --legacy-peer-deps
```

### 2. 启动开发服务器
```bash
npm run dev
```

项目将在 http://localhost:5173 启动

### 3. 访问应用
- 打开浏览器访问 http://localhost:5173
- 直接跳转到 Chat 页面：http://localhost:5173/chat

## 主要功能

### Chat 页面 (/chat)
- **左侧菜单栏**：Dashboard、Projects、Runs、TestCases、Chat
- **Chat 页面布局**：
  - 左侧：会话列表（支持创建、重命名、删除）
  - 右侧：聊天区域（消息列表 + 输入框）

### 核心功能
1. **多会话管理**
   - 创建新对话
   - 重命名对话
   - 删除对话
   - 会话数据自动保存到浏览器

2. **聊天交互**
   - 输入消息并发送
   - 支持多行输入（Shift+Enter）
   - Enter 发送消息
   - 字符计数显示

3. **测试执行集成**
   - 自动识别运行相关的命令（"运行"、"执行"、"测试"等）
   - 显示运行卡片（运行状态、结果、耗时、失败步骤、工件）
   - 实时轮询获取运行状态

## API 集成

应用自动代理 API 请求到后端：
- 后端地址：http://localhost:8081
- API 路径：/api/*

确保后端服务正在运行，否则 API 调用会失败。

## 文件结构

```
frontend/src/
├── api/              # API 客户端
├── components/       # React 组件
├── hooks/           # 自定义 Hooks
├── layout/          # 布局组件
├── pages/           # 页面组件
├── types/           # TypeScript 类型
├── App.tsx          # 主应用
└── main.tsx         # 入口文件
```

## 常见问题

### Q: 启动时报错 "Failed to resolve import"
A: 检查所有 TypeScript 导入语句是否正确，确保导入了正确的文件。

### Q: API 请求失败
A: 确保后端服务运行在 http://localhost:8081，且 API 端点正确实现。

### Q: 会话数据丢失
A: 应用使用浏览器 localStorage 保存会话。检查浏览器是否禁用了存储，或清除了缓存。

### Q: 聊天消息不显示
A: 打开浏览器开发者工具 (F12)，查看 Console 标签中是否有错误信息。

## 构建生产版本

```bash
npm run build
```

构建后的文件位于 `dist/` 目录，可以部署到静态服务器。

## 类型检查

```bash
npm run type-check
```

检查 TypeScript 类型是否正确。

## 浏览器兼容性

- Chrome >= 90
- Firefox >= 88
- Safari >= 14
- Edge >= 90

## 开发小贴士

1. **热模块替换 (HMR)**：修改代码后会自动刷新，无需手动重启
2. **开发者工具**：安装 React DevTools 浏览器扩展以更好地调试
3. **类型检查**：在提交前运行 `npm run type-check` 确保没有类型错误

## 下一步

- 实现其他页面的功能（Projects、TestCases、Runs）
- 添加更多高级功能（搜索、导出、深色主题等）
- 优化性能（虚拟滚动、WebSocket 实时推送）

## 联系与支持

如有问题，请查看 README.md 或提交 issue。
