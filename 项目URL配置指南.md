# 项目URL配置示例

## 什么是项目URL配置？

项目URL配置是指在项目中预设需要进行页面分析的URL列表。当用户选择该项目时，系统会自动分析这些URL的页面快照，提取页面元素信息供LLM在生成测试用例时使用。

## 配置方式

### 方式1: 创建项目时配置（推荐）

在创建项目的API请求中包含`urls`字段：

```json
POST /api/projects
Content-Type: application/json

{
  "name": "我的电商平台",
  "baseUrl": "https://example.com",
  "allowedDomains": [
    "example.com",
    "api.example.com"
  ],
  "urls": [
    "https://example.com/login",
    "https://example.com/register",
    "https://example.com/products",
    "https://example.com/cart",
    "https://example.com/checkout"
  ],
  "environment": "test",
  "description": "电商平台测试项目"
}
```

### 方式2: 更新现有项目

```json
PUT /api/projects/{projectId}
Content-Type: application/json

{
  "urls": [
    "https://example.com/login",
    "https://example.com/dashboard",
    "https://example.com/settings"
  ]
}
```

### 方式3: 在前端项目管理界面中编辑

（如果前端有项目编辑功能，可以在那里配置）

## 配置示例

### 示例1: 企业管理系统

```json
{
  "name": "企业ERP系统",
  "baseUrl": "https://erp.company.com",
  "urls": [
    "https://erp.company.com/login",
    "https://erp.company.com/dashboard",
    "https://erp.company.com/employees",
    "https://erp.company.com/departments",
    "https://erp.company.com/reports",
    "https://erp.company.com/settings"
  ]
}
```

### 示例2: SaaS应用

```json
{
  "name": "项目管理工具",
  "baseUrl": "https://pm-tool.com",
  "urls": [
    "https://pm-tool.com/login",
    "https://pm-tool.com/signup",
    "https://pm-tool.com/projects",
    "https://pm-tool.com/tasks",
    "https://pm-tool.com/team",
    "https://pm-tool.com/settings",
    "https://pm-tool.com/profile"
  ]
}
```

### 示例3: 内容管理系统

```json
{
  "name": "CMS系统",
  "baseUrl": "https://cms.example.com",
  "urls": [
    "https://cms.example.com/admin/login",
    "https://cms.example.com/admin/dashboard",
    "https://cms.example.com/admin/articles",
    "https://cms.example.com/admin/comments",
    "https://cms.example.com/admin/users",
    "https://cms.example.com/public/home",
    "https://cms.example.com/public/blog"
  ]
}
```

## 最佳实践

### 1. 选择关键页面
配置最常用的、最需要测试的页面，而不是所有页面：
```json
// ✅ 好的做法：选择关键页面
"urls": [
  "https://example.com/login",           // 认证关键
  "https://example.com/checkout",        // 交易关键
  "https://example.com/user-profile"     // 用户管理关键
]

// ❌ 不必要：配置太多页面
"urls": [
  "https://example.com/login",
  "https://example.com/login/forgot-password",
  "https://example.com/login/reset-password",
  "... 100多个页面 ..."
]
```

### 2. 确保URL可访问
```json
// ✅ 好的做法：所有URL都可以访问
"urls": [
  "https://staging.example.com/login",
  "https://staging.example.com/products"
]

// ❌ 问题：某些URL可能被限制
"urls": [
  "https://example.com/admin/secret",    // 可能需要特殊权限
  "https://internal.example.com/..."     // 可能无法外网访问
]
```

### 3. 使用一致的域名
```json
// ✅ 好的做法：使用相同的域名
"baseUrl": "https://example.com",
"urls": [
  "https://example.com/page1",
  "https://example.com/page2"
]

// ⚠️ 需要注意：多个域名
"baseUrl": "https://example.com",
"urls": [
  "https://example.com/page1",
  "https://staging.example.com/page2",   // 不同的域名
  "https://api.example.com/page3"        // API域名
]
```

### 4. URL数量建议
```json
// 推荐：5-10个关键页面
// 这样既能覆盖主要功能，又不会分析过多页面
"urls": [
  "...",  // 1
  "...",  // 2
  "...",  // 3
  "...",  // 4
  "...",  // 5
]
```

## 运行时动态添加

除了项目配置外，用户还可以在对话中动态添加URL进行分析：

```
用户: "我还需要分析 https://example.com/special-page"
系统: 自动分析该页面
用户: "基于这个页面生成一个测试用例"
系统: 使用已分析的页面信息生成测试用例
```

这样既保持了项目配置的稳定性，又提供了灵活性。

## 故障排查

### URL分析失败的常见原因

1. **网络不可达**
   ```
   问题：URL无法访问（超时或拒绝连接）
   解决：检查URL是否正确，确保网络连接正常
   ```

2. **需要认证**
   ```
   问题：页面需要登录或特殊权限
   解决：使用可公开访问的页面，或在认证后的URL
   ```

3. **URL格式错误**
   ```
   问题：URL格式不正确
   解决：确保使用完整的URL：https://example.com/path
   ```

4. **防护限制**
   ```
   问题：服务器可能限制自动化访问
   解决：检查robots.txt或服务器防护策略
   ```

## 查看已配置的URLs

获取项目已配置的URL列表：

```bash
# 获取项目的URLs
GET /api/projects/{projectId}/urls

# 响应示例
{
  "projectId": "project-123",
  "urls": [
    "https://example.com/login",
    "https://example.com/products"
  ],
  "count": 2
}
```

## 与其他功能的集成

### 与LLM生成的集成
```
用户选择项目 + 配置URLs
    ↓
系统自动分析页面快照
    ↓
提取页面元素信息
    ↓
LLM生成测试用例时包含这些信息
    ↓
生成的用例自动使用正确的选择器
```

### 与批量保存的集成
```
用户生成多个基于已分析页面的测试用例
    ↓
所有用例都自动关联到项目
    ↓
点击批量保存
    ↓
所有用例保存到数据库，关联到项目和会话
```

## 总结

- **项目URL配置**：预设需要分析的关键页面
- **自动分析**：选择项目时自动进行页面分析
- **动态补充**：对话中可以随时添加额外的URL
- **质量提升**：让LLM能够使用真实的页面元素信息生成更准确的测试用例
- **灵活高效**：既稳定又灵活的设计方式

