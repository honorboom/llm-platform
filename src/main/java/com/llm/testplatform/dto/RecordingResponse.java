package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 录制响应 DTO 集合
 */
public class RecordingResponse {

    /**
     * 开始录制响应
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StartRecordingResponse {
        private String recordingId;
        private String status;
        private String targetUrl;
        private String wsDebugUrl;
        private LocalDateTime startedAt;
        private LocalDateTime expiresAt;
    }

    /**
     * 停止录制响应
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StopRecordingResponse {
        private String recordingId;
        private String status;
        private String traceRef;
        private String harRef;
        private String manifestRef;
        private List<String> snapshotIds;
        private Integer userStepsCount;
        private Long durationMs;
        private Map<String, Object> networkSummary;
        private LocalDateTime stoppedAt;
    }

    /**
     * 加固录制响应
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class HardenRecordingResponse {
        private String recordingId;
        private String status;
        private String planIrRef;
        private String planIrHash;
        private String testId;
        private String testName;
        private String dslHash;
        private String compilerVersion;
        private String promptVersion;
        private Integer stepsCount;
        private Integer assertionsCount;
        private LocalDateTime hardenedAt;
        private Long hardenDurationMs;
        private Boolean repairApplied;
        private String repairReason;
        private List<FragileStep> fragileSteps;

        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        @Builder
        public static class FragileStep {
            private Integer stepIndex;
            private String selector;
            private String reason;
            private String suggestion;
        }
    }

    /**
     * 录制详情响应
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RecordingDetailResponse {
        private String id;
        private String projectId;
        private String name;
        private String goal;
        private String status;
        private String targetUrl;

        // 录制阶段信息
        private RecordingPhase recordingPhase;

        // 加固阶段信息
        private HardenPhase hardenPhase;

        // 回归运行记录
        private List<RegressionRun> regressionRuns;

        // 血缘追踪
        private Lineage lineage;

        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;

        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        @Builder
        public static class RecordingPhase {
            private String traceRef;
            private String harRef;
            private String manifestRef;
            private String assetDir;
            private List<String> snapshotIds;
            private Integer stepCount;
            private Long durationMs;
            private LocalDateTime startedAt;
            private LocalDateTime stoppedAt;
        }

        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        @Builder
        public static class HardenPhase {
            private String planIrRef;
            private String planIrHash;
            private String testId;
            private String compilerVersion;
            private String promptVersion;
            private String promptHash;
            private Long hardenDurationMs;
            private LocalDateTime hardenedAt;
            private String errorMessage;
        }

        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        @Builder
        public static class RegressionRun {
            private String runId;
            private String status;
            private String result;
            private Long durationMs;
            private LocalDateTime startedAt;
            private LocalDateTime endedAt;
        }

        @Data
        @NoArgsConstructor
        @AllArgsConstructor
        @Builder
        public static class Lineage {
            private String recordingId;
            private String testId;
            private String planIrHash;
            private String compilerVersion;
            private String promptVersion;
            private String promptHash;
            private LocalDateTime recordedAt;
            private LocalDateTime hardenedAt;
            private LocalDateTime expiresAt;
        }
    }
}
