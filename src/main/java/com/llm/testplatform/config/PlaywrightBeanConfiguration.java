package com.llm.testplatform.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.playwright.PlaywrightConfig;
import com.llm.testplatform.playwright.PlaywrightContextManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PreDestroy;

/**
 * Playwright Spring Bean 配置
 *
 * 职责：
 * 1. 初始化 PlaywrightContextManager 为 Spring Bean
 * 2. 管理其生命周期（初始化和销毁）
 * 3. 为 PageSnapshotService 注入依赖
 */
@Configuration
@EnableConfigurationProperties(PlaywrightConfig.class)
@Slf4j
public class PlaywrightBeanConfiguration {

    private PlaywrightContextManager playwrightContextManager;

    /**
     * 创建 PlaywrightContextManager Bean
     *
     * @param config Playwright 配置（从 application.yml 中读取）
     * @param objectMapper JSON 对象映射器
     * @return PlaywrightContextManager 实例
     */
    @Bean(name = "playwrightContextManager")
    public PlaywrightContextManager playwrightContextManager(PlaywrightConfig config, ObjectMapper objectMapper) {
        log.info("初始化 PlaywrightContextManager Bean");

        this.playwrightContextManager = new PlaywrightContextManager(config, objectMapper);

        // 可选：在应用启动时初始化 Playwright
        // 如果不在这里初始化，则在第一次创建上下文时进行延迟初始化
        if (config.isInitializeOnStartup()) {
            try {
                log.info("应用启动时初始化 Playwright");
                playwrightContextManager.initialize();
            } catch (Exception e) {
                log.warn("应用启动时 Playwright 初始化失败，将在首次使用时初始化", e);
            }
        }

        return playwrightContextManager;
    }

    /**
     * 应用关闭时清理资源
     * 销毁所有打开的浏览器上下文和 Playwright 实例
     */
    @PreDestroy
    public void cleanup() {
        if (playwrightContextManager != null) {
            try {
                log.info("应用关闭，正在关闭所有 Playwright 资源");
                playwrightContextManager.closeAll();
                log.info("✅ 所有 Playwright 资源已成功关闭");
            } catch (Exception e) {
                log.error("❌ 关闭 Playwright 资源时出错", e);
            }
        }
    }
}

