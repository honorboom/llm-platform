# 后端快速启动指南

## 🚀 项目概览

这是一个 **LLM 驱动的端到端自动化测试平台**的后端实现。前端用中文描述测试意图，后端调用 Claude API 生成测试 DSL，然后自动执行测试。

## 📋 已实现的功能

### ✅ 核心 API 接口 (6 个大类)

| 接口 | 方法 | 功能 |
|------|------|------|
| `/api/projects` | POST | 创建项目 |
| `/api/projects` | GET | 列表项目 |
| `/api/projects/{id}` | GET/PUT/DELETE | 项目管理 |
| `/api/projects/{id}/test-connectivity` | POST | 连接测试 |
| `/api/testcases` | POST | 创建测试用例 |
| `/api/testcases` | GET | 列表用例 |
| `/api/testcases/{id}` | GET/DELETE | 用例管理 |
| **`/api/runs`** | **POST** | **创建运行（核心）** |
| `/api/runs` | GET | 列表运行 |
| `/api/runs/{id}` | GET/DELETE | 运行详情 |
| `/api/runs/{id}/steps` | GET | 步骤详情 |
| `/api/llm/generate-dsl` | POST | LLM 生成 DSL |
| `/api/llm/chat` | POST | LLM 对话 |

### ✅ 核心服务 (7 个)

- **ProjectService** - 项目管理
- **TestCaseService** - 测试用例管理
- **RunService** - 运行管理（新增 updateRunLlmPlan）
- **LlmService** - LLM 驱动（意图→DSL）
- **ExecutionService** - 测试执行引擎
- **WorkerService** - 异步队列处理
- **GlobalExceptionHandler** - 统一异常处理

### ✅ 执行器 (2 个)

- **UIExecutor** - Playwright 自动化 (UI 步骤)
- **ApiExecutor** - OkHttp API 调用 (API 步骤)

### ✅ LLM 集成

- **AnthropicLlmProvider** - Claude API 集成
  - 构建系统提示词
  - 调用 /v1/messages 端点
  - 解析和验证生成的 DSL

### ✅ 全局异常处理

- 统一错误响应格式
- 细分异常类型处理
- 友好的错误消息

## 🔧 环境配置

### 1. 必要环境
```bash
# Java 17+
java -version

# MySQL 8.2+
mysql -V

# Redis 7.x+
redis-cli ping  # 应返回 PONG
```

### 2. 环境变量配置

复制 `.env.example` 并修改：
```bash
cp .env.example .env
```

编辑 `.env` 文件：
```env
# LLM API
ANTHROPIC_AUTH_TOKEN=your-api-key-here
ANTHROPIC_BASE_URL=https://api.anthropic.com

# MySQL
# 默认配置在 application.yml (localhost:3306, root:757888)

# Redis
# 默认配置在 application.yml (localhost:6379)

# Worker
WORKER_ENABLED=true
```

### 3. 数据库初始化

```bash
# 使用 MySQL 命令行
mysql -u root -p757888 < src/main/resources/init.sql

# 或者通过 MySQL GUI 客户端执行 SQL
```

## 🏃 启动后端

### 方式 1: Maven 命令行
```bash
# 编译和打包
mvn clean package -DskipTests

# 运行 JAR
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar
```

### 方式 2: IDE 直接运行
1. 打开 IDE (IntelliJ IDEA / Eclipse / VS Code)
2. 打开项目 `llm-platform`
3. 找到 `com.llm.testplatform.Application` 类
4. 右键 → Run (或按 F5)

### 方式 3: Docker Compose（推荐用于完整环境）
```bash
docker-compose up
# 这会自动启动 MySQL、Redis 和应用
```

### ✅ 验证启动成功

应该看到以下日志：
```
======================================
LLM 测试平台已启动
======================================
后端 API 地址: http://localhost:8081/api
Swagger 文档: http://localhost:8081/swagger-ui.html
======================================
```

并且应该看到：
```
Worker 已启动，开始轮询队列...
```

## 🧪 测试 API

### 方式 1: 使用测试脚本
```bash
bash test-api.sh
```

这会自动执行以下操作：
1. 创建项目
2. 创建测试用例
3. 创建运行
4. 查询结果
5. 列表接口

### 方式 2: 使用 cURL

**创建项目：**
```bash
curl -X POST http://localhost:8081/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "测试项目",
    "baseUrl": "https://example.com",
    "allowedDomains": ["example.com"]
  }'
```

**创建运行（LLM 生成 DSL）：**
```bash
curl -X POST http://localhost:8081/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "xxx-xxx-xxx",
    "intentText": "请测试用户登录功能",
    "triggeredBy": "manual"
  }'
```

**获取运行详情：**
```bash
curl http://localhost:8081/api/runs/{runId}
```

### 方式 3: 使用 Postman

1. 打开 Postman
2. 导入 `postman-collection.json` (如果有)
3. 设置 Base URL: `http://localhost:8081/api`
4. 逐个运行请求

## 📚 项目结构

```
src/main/java/com/llm/testplatform/
├── Application.java                    # 启动类
├── controller/
│   ├── ProjectController.java          # 项目 API
│   ├── TestCaseController.java         # 用例 API
│   ├── RunController.java              # 运行 API ✓ 增强
│   ├── LlmController.java              # LLM API
│   └── UIController.java
├── service/
│   ├── ProjectService.java
│   ├── TestCaseService.java
│   ├── RunService.java                 # ✓ 新增 updateRunLlmPlan
│   ├── LlmService.java
│   ├── ExecutionService.java
│   └── WorkerService.java
├── executor/
│   ├── Executor.java                   # 接口
│   ├── UIExecutor.java                 # Playwright 执行
│   └── ApiExecutor.java                # OkHttp 执行
├── llm/
│   └── LlmProvider.java                # Claude API 集成
├── model/
│   ├── Project.java
│   ├── TestCase.java
│   ├── Run.java
│   ├── StepResult.java
│   └── Artifact.java
├── dto/
│   ├── CreateProjectRequest.java
│   ├── CreateTestCaseRequest.java
│   ├── CreateRunRequest.java
│   ├── RunResponse.java
│   └── TestDsl.java
├── mapper/
│   ├── ProjectMapper.java
│   ├── TestCaseMapper.java
│   ├── RunMapper.java
│   ├── StepResultMapper.java
│   └── ArtifactMapper.java
├── exception/
│   ├── GlobalExceptionHandler.java     # ✓ 新增 统一异常处理
│   ├── ValidationException.java
│   ├── ExecutionException.java
│   ├── LlmException.java
│   └── TestPlatformException.java
├── config/
│   ├── HttpClientConfig.java
│   ├── RedisConfig.java
│   ├── PlaywrightConfig.java
│   ├── JacksonConfig.java
│   └── MyBatisConfig.java
└── util/
    ├── DslValidator.java
    ├── SelectorParser.java
    └── ArtifactPathUtil.java

src/main/resources/
├── application.yml                     # Spring Boot 配置
├── init.sql                           # 数据库初始化脚本
└── mapper/                            # MyBatis XML 映射
    ├── ProjectMapper.xml
    ├── TestCaseMapper.xml
    ├── RunMapper.xml
    ├── StepResultMapper.xml
    └── ArtifactMapper.xml
```

## 🔄 工作流示例

### 场景：用户通过意图文本创建和执行测试

```
1. 用户 (前端)
   ↓
   POST /api/runs
   {
     "projectId": "xxx",
     "intentText": "测试登录流程"
   }
   ↓
2. RunController (控制器)
   ↓
   调用 LlmService.createRunFromIntent()
   ↓
3. LlmService (业务逻辑)
   ↓
   调用 AnthropicLlmProvider (Claude API)
   ↓
4. Claude API
   ↓
   生成结构化 DSL JSON
   ↓
5. 返回给 LlmService
   ↓
   验证 DSL (DslValidator)
   ↓
   保存到 Run 表
   ↓
   入队到 Redis (WorkerService)
   ↓
6. WorkerService (异步线程)
   ↓
   从 Redis 队列取出 runId
   ↓
   调用 ExecutionService
   ↓
7. ExecutionService
   ├─ UI 步骤 → UIExecutor (Playwright)
   ├─ API 步骤 → ApiExecutor (OkHttp)
   └─ 捕获工件 (截图、trace)
   ↓
8. 保存结果到数据库
   ↓
9. 用户查询结果
   GET /api/runs/{runId}
   ↓
   返回详细信息 (状态、结果、步骤等)
```

## 📊 数据库表结构

| 表名 | 说明 | 主要字段 |
|------|------|---------|
| projects | 项目 | id, name, baseUrl, allowedDomains, environment |
| test_cases | 测试用例 | id, projectId, name, dslJson, tags |
| runs | 运行 | id, projectId, testcaseId, status, result, llmPlanJson |
| step_results | 步骤结果 | id, runId, stepId, status, error, timingMs |
| artifacts | 工件 | id, runId, type, filePath, fileSize |

## 🐛 常见问题排查

### Q1: 启动时提示 "连接数据库失败"
```
解决方案:
1. 确保 MySQL 已启动: mysql.server start
2. 验证连接信息: mysql -u root -p757888 -h localhost
3. 检查 application.yml 中的数据库配置
```

### Q2: 启动时提示 "Redis 连接失败"
```
解决方案:
1. 确保 Redis 已启动: redis-server
2. 验证连接: redis-cli ping
3. 默认端口 6379 是否被占用
```

### Q3: LLM API 报错 "API Key 未配置"
```
解决方案:
1. 设置环境变量: export ANTHROPIC_AUTH_TOKEN=sk-...
2. 或编辑 .env 文件
3. 重启应用
```

### Q4: 运行创建成功但没有执行
```
解决方案:
1. 检查日志: Worker 已启动？
2. 查看 application.yml: worker.enabled=true
3. 检查 Redis 队列: redis-cli LLEN test-runs
```

## 📖 相关文档

- [详细实现说明](./BACKEND_IMPLEMENTATION.md) - 完整的 API 文档和工作流说明
- [快速开始指南](./QUICKSTART.md) - 项目总体快速开始
- [README.md](./README.md) - 项目概览

## 💡 开发建议

### 调试技巧

1. **查看实时日志：**
   ```bash
   # 在 IDE 中查看 Run 输出面板
   # 或从终端运行:
   tail -f /path/to/application.log
   ```

2. **Redis 监控：**
   ```bash
   redis-cli
   > MONITOR          # 监控所有命令
   > LLEN test-runs   # 查看队列长度
   > LRANGE test-runs 0 -1  # 查看队列内容
   ```

3. **数据库查询：**
   ```sql
   -- 查看运行列表
   SELECT id, projectId, status, result, createdAt FROM runs;

   -- 查看步骤结果
   SELECT stepId, status, error FROM step_results WHERE runId = 'xxx';
   ```

### 性能优化建议

1. 对 `runs` 表的查询添加索引
2. 实现分页查询而不是一次加载所有数据
3. 使用连接池优化数据库连接
4. 缓存经常访问的项目配置

## ✨ 完成的功能清单

- ✅ 项目管理 CRUD
- ✅ 测试用例管理 CRUD
- ✅ **运行管理增强** (支持 intentText 和 testcaseId)
- ✅ LLM 集成 (Anthropic Claude)
- ✅ 异步 Worker 处理
- ✅ 全局异常处理
- ✅ 数据验证
- ✅ 日志记录
- ✅ UI 执行器 (Playwright)
- ✅ API 执行器 (OkHttp)

## 🚧 下一步计划

- [ ] 添加 Swagger/OpenAPI 文档
- [ ] 实现数据导出 (Excel, PDF)
- [ ] 添加运行历史对比功能
- [ ] 实现多项目统计报表
- [ ] 支持定时运行任务
- [ ] 添加通知告警功能

---

**版本**: 0.1.0
**最后更新**: 2024-02-10
**状态**: ✅ 核心功能完成，可用于开发和测试
