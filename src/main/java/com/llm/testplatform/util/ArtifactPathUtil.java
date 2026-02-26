package com.llm.testplatform.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 工件路径工具类
 */
@Component
public class ArtifactPathUtil {

    @Value("${artifact.base-path:/data/artifacts}")
    private String basePath;

    public ArtifactPathUtil() {
    }

    public ArtifactPathUtil(String basePath) {
        this.basePath = basePath;
    }

    public String getBasePath() {
        return basePath;
    }

    public String getRunPath(String runId) {
        return basePath + "/" + runId;
    }

    public String getTraceDir(String runId) {
        return getRunPath(runId);
    }

    public String getScreenshotDir(String runId) {
        return getRunPath(runId) + "/screenshots";
    }

    public String getNetworkDir(String runId) {
        return getRunPath(runId) + "/network";
    }

    public String getApiDir(String runId) {
        return getRunPath(runId) + "/api";
    }

    public String getLogPath(String runId) {
        return getRunPath(runId) + "/run.log";
    }
}
