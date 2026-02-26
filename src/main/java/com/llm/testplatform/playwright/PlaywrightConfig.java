package com.llm.testplatform.playwright;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Playwright 配置属性类
 * 对应 application.yml 中的 playwright 配置
 */
@ConfigurationProperties(prefix = "playwright")
@Getter
@Setter
@NoArgsConstructor
public class PlaywrightConfig {

    // 浏览器配置
    private String browserType = "chromium";  // chromium, firefox, webkit
    private boolean headless = true;
    private int timeout = 30000;  // ms
    private int navigationTimeout = 30000;  // ms

    // 视口配置
    private int viewportWidth = 1920;
    private int viewportHeight = 1080;
    private String deviceName = "Desktop";  // 设备名称或 null

    // 网络配置
    private String userAgent;  // 自定义 user-agent，null 则使用默认
    private boolean acceptInsecureCerts = false;
    private String httpProxy;  // HTTP 代理地址

    // 性能和资源
    private boolean recordVideo = false;
    private String recordVideoDir = "./test-results/videos";
    private boolean recordTrace = true;
    private String recordTraceDir = "./test-results/traces";
    private int screenshotScale = 1;  // 截图缩放比例

    // 页面采集相关
    private boolean collectPageMetrics = true;
    private boolean captureNetworkHar = true;
    private String harDir = "./test-results/har";
    private boolean captureConsole = true;
    private boolean captureNetworkLog = true;

    // 页面快照采集
    private boolean enablePageSnapshot = true;
    private int snapshotTimeoutMs = 5000;
    private int maxPageDataSizeKb = 2048;  // 单个快照最大 2MB

    // 重试和等待配置
    private int maxRetries = 3;
    private int retryDelay = 1000;  // ms
    private int waitForNavigationTimeout = 30000;  // ms

    // 语言和地区
    private String locale = "zh-CN";
    private String timezone = "Asia/Shanghai";
    private String geolocation;  // 格式: "lat,lon"

    // 存储路径
    private String artifactBaseDir = "./test-results/artifacts";
    private String snapshotDir = "./test-results/snapshots";
    private String uploadDir = "./test-results/uploads";

    // 初始化配置
    private boolean initializeOnStartup = false;  // 是否在应用启动时初始化 Playwright

    /**
     * 验证配置
     */
    public void validate() {
        if (!browserType.matches("chromium|firefox|webkit")) {
            throw new IllegalArgumentException("无效的浏览器类型: " + browserType);
        }
        if (viewportWidth <= 0 || viewportHeight <= 0) {
            throw new IllegalArgumentException("视口宽高必须 > 0");
        }
        if (timeout <= 0) {
            throw new IllegalArgumentException("超时时间必须 > 0");
        }
    }
}
