# LLM 测试平台 - 快速启动指南

## 一句话启动

```bash
# 前提：已安装 Docker 和 Docker Compose
cd llm-test-platform
export LLM_API_KEY=sk-your-openai-key
docker-compose up -d
sleep 30  # 等待应用启动
bash scripts/demo.sh
```

## 详细步骤

### 1. 克隆/创建项目

```bash
# 项目已在 d:\project\mock_dsp_demo\llm-platform
cd d:\project\mock_dsp_demo\llm-platform
```

### 2. 配置环境

```bash
# 复制示例配置
cp .env.example .env

# 编辑 .env，设置 LLM API Key
# Linux/Mac
nano .env
# Windows PowerShell
notepad .env
```

关键配置项：
- `LLM_API_KEY`: OpenAI API Key（如 sk-...）
- `POSTGRES_PASSWORD`: 数据库密码
- `REDIS_HOST/PORT`: Redis 地址（默认 redis:6379）

### 3. 启动服务

```bash
# 启动所有服务（API + Worker + PostgreSQL + Redis）
docker-compose up -d

# 检查状态
docker-compose ps

# 查看日志
docker-compose logs -f api

# 等待 "Application started" 或 "Spring Boot" 日志
```

### 4. 运行演示

```bash
# 方式一：运行完整 demo 脚本
bash scripts/demo.sh

# 方式二：手动 curl 命令（参考下方 "API 快速命令"）
```

### 5. 查看结果

```bash
# Web UI
# 打开浏览器：http://localhost:8080/ui/runs

# API
# 查询最后一个运行：
curl http://localhost:8080/api/runs/\{runId\}

# 停止服务
docker-compose down
```

---

## API 快速命令

### 创建项目

```bash
curl -X POST http://localhost:8080/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Test Project",
    "baseUrl": "https://example.com",
    "allowedDomains": ["example.com"]
  }' | jq .
```

保存返回的 `id` 为 `PROJECT_ID`

### 提交运行（方式 A：使用保存的用例）

```bash
# 先查看示例 DSL
cat examples/login_smoke.json

# 保存为测试用例
DSL_JSON=$(cat examples/login_smoke.json | jq -Rs .)
curl -X POST http://localhost:8080/api/testcases \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "'$PROJECT_ID'",
    "name": "Login Test",
    "dslJson": '$DSL_JSON'
  }' | jq .

# 提交运行
curl -X POST http://localhost:8080/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "'$PROJECT_ID'",
    "testcaseId": "'$TESTCASE_ID'"
  }' | jq .
```

### 提交运行（方式 B：基于意图文本）

```bash
curl -X POST http://localhost:8080/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "'$PROJECT_ID'",
    "intentText": "请测试用户登录功能。填入邮箱和密码，点击登录按钮，验证是否进入仪表板"
  }' | jq .
```

保存返回的 `id` 为 `RUN_ID`

### 查询运行状态

```bash
# 获取运行状态和摘要
curl http://localhost:8080/api/runs/$RUN_ID | jq .

# 获取所有步骤结果
curl http://localhost:8080/api/runs/$RUN_ID/steps | jq .

# 轮询等待完成（shell 脚本）
while true; do
  STATUS=$(curl -s http://localhost:8080/api/runs/$RUN_ID | jq -r '.status')
  echo "Status: $STATUS"
  [ "$STATUS" = "DONE" ] && break
  sleep 2
done
```

### 列表查询

```bash
# 列表所有项目
curl http://localhost:8080/api/projects | jq .

# 列表项目的所有测试用例
curl "http://localhost:8080/api/testcases?projectId=$PROJECT_ID" | jq .

# 列表项目的所有运行
curl "http://localhost:8080/api/runs?projectId=$PROJECT_ID" | jq .
```

---

## 故障排查快速指令

### 检查服务健康

```bash
# 检查 API 服务
curl -v http://localhost:8080/api/projects

# 检查数据库连接
docker-compose exec postgres psql -U postgres -d test_platform -c "SELECT 1"

# 检查 Redis 连接
docker-compose exec redis redis-cli ping

# 检查 Worker 日志
docker-compose logs -f worker
```

### 查看日志

```bash
# API 日志（最后 100 行）
docker-compose logs --tail=100 api

# Worker 日志
docker-compose logs --tail=100 worker

# 数据库日志
docker-compose logs --tail=100 postgres

# 实时日志
docker-compose logs -f
```

### 重启服务

```bash
# 重启 API
docker-compose restart api

# 重启 Worker
docker-compose restart worker

# 重启所有
docker-compose restart
```

### 清理数据

```bash
# 停止并删除容器，保留数据卷
docker-compose down

# 完全清理（包括数据库和 Redis）
docker-compose down -v

# 重新启动
docker-compose up -d
```

### 调试 Playwright

```bash
# 启用 headless=false 看浏览器
# 编辑 docker-compose.yml，设置：
# PLAYWRIGHT_HEADLESS=false

# 或在本地开发时：
export PLAYWRIGHT_HEADLESS=false
java -jar target/*.jar
```

---

## 本地开发（不用 Docker）

### 前置条件

- Java 17+
- Maven 3.9+
- PostgreSQL 15+
- Redis 7+

### 启动步骤

```bash
# 1. 启动数据库和 Redis
# 假设已安装，手动启动或用 Docker
docker run -d --name pg -e POSTGRES_PASSWORD=password -p 5432:5432 postgres:15
docker run -d --name redis -p 6379:6379 redis:7

# 2. 配置环境变量
export LLM_API_KEY=sk-your-key
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/test_platform

# 3. 构建项目
mvn clean package

# 4. 启动 API
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar

# 5. 在另一个终端启动 Worker
export WORKER_ENABLED=true
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar

# 6. 运行 demo
bash scripts/demo.sh
```

---

## 常见问题

### Q: "API 服务不可用"
A: 检查容器是否正在运行：`docker-compose ps`。查看日志：`docker-compose logs api`

### Q: "LLM API 调用失败"
A: 检查 `LLM_API_KEY` 是否正确设置，网络是否连通，API 限额是否超出

### Q: "Playwright 超时"
A: 增加 `PLAYWRIGHT_TIMEOUT` 值（毫秒），或检查被测网站是否正常响应

### Q: "数据库连接错误"
A: 检查 PostgreSQL 是否启动，密码是否正确，初始化是否完成

### Q: "Worker 没有处理任务"
A: 检查 `WORKER_ENABLED=true`，检查 Redis 连接正常

### Q: "如何下载 Trace 或截图"
A: 工件保存在 `/data/artifacts/{runId}/`。如果用 Docker，查看卷挂载目录

---

## 示例完整流程

```bash
#!/bin/bash

# 保存为 run_demo.sh，执行 bash run_demo.sh

echo "=== Step 1: 启动服务 ==="
docker-compose up -d
sleep 30

echo "=== Step 2: 创建项目 ==="
PROJECT=$(curl -s -X POST http://localhost:8080/api/projects \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Demo",
    "baseUrl": "https://demo.example.com",
    "allowedDomains": ["example.com"]
  }')
PROJECT_ID=$(echo $PROJECT | jq -r '.id')
echo "Project ID: $PROJECT_ID"

echo "=== Step 3: 提交运行 ==="
RUN=$(curl -s -X POST http://localhost:8080/api/runs \
  -H "Content-Type: application/json" \
  -d '{
    "projectId": "'$PROJECT_ID'",
    "intentText": "测试登录页面加载是否正常"
  }')
RUN_ID=$(echo $RUN | jq -r '.id')
echo "Run ID: $RUN_ID"

echo "=== Step 4: 等待完成 ==="
for i in {1..60}; do
  STATUS=$(curl -s http://localhost:8080/api/runs/$RUN_ID | jq -r '.status')
  echo "[$i] Status: $STATUS"
  [ "$STATUS" = "DONE" ] && break
  sleep 1
done

echo "=== Step 5: 查看结果 ==="
curl -s http://localhost:8080/api/runs/$RUN_ID | jq .

echo "=== 完成 ==="
```

---

## 更多资源

- 完整文档：[README.md](README.md)
- 项目总结：[PROJECT_SUMMARY.md](PROJECT_SUMMARY.md)
- 示例 DSL：
  - [login_smoke.json](examples/login_smoke.json) - 登录流程
  - [api_contract.json](examples/api_contract.json) - API 测试
- Docker 配置：[docker-compose.yml](docker-compose.yml)
- 应用配置：[src/main/resources/application.yml](src/main/resources/application.yml)

---

**最后更新**：2024-02-10
