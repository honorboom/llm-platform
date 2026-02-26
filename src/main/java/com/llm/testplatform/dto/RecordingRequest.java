package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 录制请求 DTO 集合
 */
public class RecordingRequest {

    /**
     * 开始录制请求
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StartRecordingRequest {
        private String projectId;
        private String name;
        private String targetUrl;
        private String goal;
        private Options options;

        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        @Builder
        public static class Options {
            @Builder.Default
            private Boolean recordHar = true;
            @Builder.Default
            private Boolean screenshotOnAction = true;
            @Builder.Default
            private Integer viewportWidth = 1920;
            @Builder.Default
            private Integer viewportHeight = 1080;
            @Builder.Default
            private String locale = "zh-CN";
            @Builder.Default
            private Integer ttlDays = 7;
        }
    }

    /**
     * 停止录制请求
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StopRecordingRequest {
        @Builder.Default
        private Boolean captureSnapshots = true;
        private String goalOverride;
    }

    /**
     * 加固录制请求
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class HardenRecordingRequest {
        private String goalOverride;
        @Builder.Default
        private Integer maxSteps = 12;
        @Builder.Default
        private Boolean includeNetworkAssertions = true;
        @Builder.Default
        private Boolean enableBoundaryTests = true;
        private Map<String, String> dataProfile;
    }
}
