package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 录制记录实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Recording {

    private String id;
    private String projectId;
    private String name;
    private String goal;
    private RecordingStatus status;
    private String targetUrl;

    private String traceRef;
    private String harRef;
    private String manifestRef;
    private String assetDir;

    private String snapshotIds;  // JSON 字符串，存储 snapshot_id 列表

    private String planIrRef;
    private String testId;
    private String planIrHash;

    private String compilerVersion;
    private String promptVersion;
    private String promptHash;

    private Integer stepCount;
    private Long durationMs;
    private Long hardenDurationMs;
    private String errorMessage;

    private LocalDateTime startedAt;
    private LocalDateTime stoppedAt;
    private LocalDateTime hardenedAt;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public enum RecordingStatus {
        RECORDING, STOPPED, HARDENING, HARDENED, FAILED
    }
}
