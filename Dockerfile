FROM maven:3.9-eclipse-temurin-17 as builder

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn clean package -DskipTests

FROM eclipse-temurin:17-alpine

WORKDIR /app

COPY --from=builder /app/target/llm-test-platform-0.1.0-SNAPSHOT.jar llm-test-platform.jar

RUN apk add --no-cache \
    curl \
    libstdc++ \
    libx11 \
    libxext \
    libxrender \
    libxrandr \
    dbus \
    x11-server \
    xvfb

# 为 Playwright 安装浏览器依赖
RUN apt-get update || true && apt-get install -y --no-install-recommends \
    libnss3 \
    libnspr4 \
    libgconf-2-4 \
    libasound2 \
    libxss1 \
    libappindicator1 \
    libindicator7 \
    fonts-liberation \
    xdg-utils \
    libappindicator3-1 \
    libgtk-3-0 \
    || true

ENV PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1

EXPOSE 8081

CMD ["java", "-jar", "llm-test-platform.jar"]
