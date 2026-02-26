# 本地开发环境启动指南

## 前置条件检查

```bash
# 1. 检查 MySQL 是否启动
mysql -u root -p757888 -e "SELECT 1" 2>/dev/null && echo "✅ MySQL 正常" || echo "❌ MySQL 未启动"

# 2. 检查 Redis 是否启动
redis-cli ping 2>/dev/null && echo "✅ Redis 正常" || echo "❌ Redis 未启动"

# 3. 检查 Java 版本
java -version
# 应该显示 Java 17 或更高版本

# 4. 检查 Maven
mvn -version
# 应该显示 Maven 3.9+
```

## 快速启动（3 步）

### 方式 A：用 Docker 构建和运行（推荐）

```bash
# 1. 进入项目目录
cd d:\project\mock_dsp_demo\llm-platform

# 2. 配置环境变量（Windows PowerShell）
$env:LLM_API_KEY = "cr_346b7f72421ff77d1a8c9c01c183cc74259bf4b6d6a9b10f6097fd8cf28f24b8"

# 或者编辑 .env 文件（已预配置）

# 3. 构建并启动
docker-compose build
docker-compose up -d

# 4. 查看日志
docker-compose logs -f api

# 5. 等待启动完成（看到 "Application started" 日志）
# 然后访问：http://localhost:8081
```

### 方式 B：本地直接运行（最简单）

```bash
# 1. 进入项目目录
cd d:\project\mock_dsp_demo\llm-platform

# 2. 配置环境变量（Windows PowerShell）
$env:LLM_API_KEY = "cr_346b7f72421ff77d1a8c9c01c183cc74259bf4b6d6a9b10f6097fd8cf28f24b8"
$env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/test_platform?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true"
$env:SPRING_DATASOURCE_USERNAME = "root"
$env:SPRING_DATASOURCE_PASSWORD = "757888"
$env:SPRING_REDIS_HOST = "localhost"
$env:SPRING_REDIS_PORT = "6379"

# 3. 构建项目
mvn clean package -DskipTests

# 4. 启动应用
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar

# 应该看到：
# 2024-02-10 11:00:00 - ... - Application started in 12.345 seconds
```

## 数据库初始化

### 创建 MySQL 数据库

```bash
# 连接 MySQL
mysql -u root -p757888

# 执行以下 SQL
CREATE DATABASE IF NOT EXISTS test_platform CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
SHOW DATABASES;

# 如果已存在，删除后重建（清空数据）
DROP DATABASE test_platform;
CREATE DATABASE test_platform CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

# 退出
exit
```

**注意**：Spring Boot 会自动通过 JPA Hibernate 创建表结构（`ddl-auto: create-drop`）

## 快速测试

### 1. 创建项目

```bash
curl -X POST http://localhost:8081/api/projects ^
  -H "Content-Type: application/json" ^
  -d "{\"name\":\"Test Project\",\"baseUrl\":\"https://example.com\",\"allowedDomains\":[\"example.com\"]}"
```

保存返回的 `id` 为 `PROJECT_ID`

### 2. 提交运行

```bash
# Windows PowerShell
$projectId = "你的-PROJECT_ID"

curl -X POST http://localhost:8081/api/runs `
  -H "Content-Type: application/json" `
  -d "{\"projectId\":\"$projectId\",\"intentText\":\"请测试登录页面加载是否正常\"}"
```

### 3. 查询状态

```bash
$runId = "你的-RUN_ID"

curl http://localhost:8081/api/runs/$runId
```

## Web UI 访问

- **运行列表**：http://localhost:8081/ui/runs
- **运行详情**：http://localhost:8081/ui/runs/{runId}

## 常见问题

### Q: MySQL 连接报错 "Access denied"
```
A: 检查密码是否为 757888，用户是否为 root
   mysql -u root -p757888 -e "SELECT 1"
```

### Q: Redis 连接报错 "Connection refused"
```
A: 检查 Redis 是否启动
   redis-cli ping

   如果显示 PONG 则正常，否则需要启动 Redis：
   redis-server
```

### Q: 应用无法启动
```
A: 查看完整日志
   java -jar target/*.jar 2>&1 | tail -50

   常见原因：
   - MySQL 未启动
   - Redis 未启动
   - MySQL 密码错误
   - 端口 8081 被占用
```

### Q: 端口 8081 被占用
```
A: 修改 application.yml 中的 server.port
   或杀死占用该端口的进程：

   Windows:
   netstat -ano | findstr :8081
   taskkill /PID <PID> /F
```

## 架构信息

| 组件 | 本地地址 | 用户名 | 密码 |
|------|--------|------|------|
| 应用 | http://localhost:8081 | - | - |
| MySQL | localhost:3306 | root | 757888 |
| Redis | localhost:6379 | - | - |
| LLM API | http://47.251.110.97:3000/api | - | - |

## 停止服务

```bash
# 方式 A（Docker）
docker-compose down

# 方式 B（本地 jar）
# 按 Ctrl+C 停止应用
```

## 开发快速命令

```bash
# 仅构建，不运行
mvn clean package -DskipTests

# 运行单元测试
mvn test

# 跳过编译直接运行（修改代码后快速验证）
mvn spring-boot:run

# 清理旧的构建产物
mvn clean

# 查看依赖树
mvn dependency:tree
```

## 调试技巧

### 启用 DEBUG 日志

修改 `application.yml`:
```yaml
logging:
  level:
    com.llm.testplatform: DEBUG
    org.springframework: DEBUG
    org.hibernate.SQL: DEBUG
    org.hibernate.type.descriptor.sql.BasicBinder: TRACE
```

### 查看 SQL 语句

修改 `application.yml`:
```yaml
jpa:
  show-sql: true
```

## 生产构建

```bash
# 构建生产 jar（不包含测试）
mvn clean package -DskipTests

# 生成的文件在 target/ 目录
ls -lh target/llm-test-platform-*.jar
```

---

**快速参考**：
```bash
# Windows PowerShell 一行启动
cd d:\project\mock_dsp_demo\llm-platform; `
$env:LLM_API_KEY="cr_346b7f72421ff77d1a8c9c01c183cc74259bf4b6d6a9b10f6097fd8cf28f24b8"; `
mvn clean package -DskipTests; `
java -jar target/llm-test-platform-0.1.0-SNAPSHOT.jar
```

然后访问 http://localhost:8081 ✅
