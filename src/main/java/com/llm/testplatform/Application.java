package com.llm.testplatform;

import com.llm.testplatform.service.WorkerService;
import io.github.cdimascio.dotenv.Dotenv;
import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

/**
 * LLM 测试平台应用启动类
 */
@SpringBootApplication
@MapperScan("com.llm.testplatform.mapper")
@Slf4j
public class Application {

    private final WorkerService workerService;

    public Application(WorkerService workerService) {
        this.workerService = workerService;
    }

    public static void main(String[] args) {
        // 加载 .env 文件中的环境变量
        Dotenv dotenv = Dotenv.configure()
                .ignoreIfMissing()
                .load();

        // 将 dotenv 中的环境变量设置到系统属性，以便 Spring Boot 可以读取
        dotenv.entries().forEach(entry -> {
            String key = entry.getKey();
            String value = entry.getValue();
            // 设置到系统环境变量
            System.setProperty(key, value);
        });

        SpringApplication.run(Application.class, args);
    }

    /**
     * 应用启动完成后启动 Worker
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("======================================");
        log.info("LLM 测试平台已启动");
        log.info("======================================");
        log.info("后端 API 地址: http://localhost:8081/api");
        log.info("Swagger 文档: http://localhost:8081/swagger-ui.html");
        log.info("======================================");

        // 启动异步 Worker 处理队列
        workerService.startWorker();
    }
}
