# ============================
# Stage 1: Maven 构建
# ============================
FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /app

# 先复制 pom.xml 利用 Docker 缓存加速依赖下载
COPY pom.xml .
RUN mvn dependency:go-offline -B

# 复制源码并构建
COPY src ./src
RUN mvn clean package -DskipTests -B

# ============================
# Stage 2: 运行时镜像
# ============================
FROM eclipse-temurin:17-jre

WORKDIR /app

# 安装 Playwright 运行所需的系统依赖
# 注意：Ubuntu 24.04 (Noble) 中部分包名带 t64 后缀
RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    libglib2.0-0t64 \
    libnss3 \
    libnspr4 \
    libdbus-1-3 \
    libatk1.0-0t64 \
    libatk-bridge2.0-0t64 \
    libcups2t64 \
    libdrm2 \
    libxcb1 \
    libxkbcommon0 \
    libatspi2.0-0t64 \
    libx11-6 \
    libxcomposite1 \
    libxdamage1 \
    libxext6 \
    libxfixes3 \
    libxrandr2 \
    libgbm1 \
    libpango-1.0-0 \
    libcairo2 \
    libasound2t64 \
    libxshmfence1 \
    fonts-noto-cjk \
    xvfb \
    && rm -rf /var/lib/apt/lists/*

# 复制构建产物
COPY --from=builder /app/target/llm-test-platform-0.1.0-SNAPSHOT.jar llm-test-platform.jar

# 创建数据目录
RUN mkdir -p /app/test-results/snapshots \
             /app/test-results/artifacts \
             /app/test-results/traces \
             /app/test-results/videos \
             /app/test-results/har \
             /app/test-results/uploads \
             /app/test-results/node-snapshots \
             /data/artifacts

# 复制数据库初始化脚本（供 docker-compose 使用）
COPY src/main/resources/init.sql /app/init.sql

ENV PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=0
ENV JAVA_OPTS="-Xms512m -Xmx1024m"

EXPOSE 8082

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar llm-test-platform.jar --spring.profiles.active=docker"]
