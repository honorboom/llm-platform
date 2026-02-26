package com.llm.testplatform.engine;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Stage 执行结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class StageResult {

    private String stageName;
    private String stageType;
    private Status status;
    @Builder.Default
    private Map<String, Object> output = new HashMap<>();
    private Long timingMs;
    private String error;
    private String errorCode;

    public enum Status {
        SUCCESS, FAILED, SKIPPED
    }

    public boolean isFailed() {
        return status == Status.FAILED;
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    public static StageResult success(String name, String type, Map<String, Object> output, long timingMs) {
        return StageResult.builder()
                .stageName(name)
                .stageType(type)
                .status(Status.SUCCESS)
                .output(output != null ? output : new HashMap<>())
                .timingMs(timingMs)
                .build();
    }

    public static StageResult failed(String name, String type, String error, String errorCode, long timingMs) {
        return StageResult.builder()
                .stageName(name)
                .stageType(type)
                .status(Status.FAILED)
                .error(error)
                .errorCode(errorCode)
                .timingMs(timingMs)
                .build();
    }

    public static StageResult skipped(String name, String type) {
        return StageResult.builder()
                .stageName(name)
                .stageType(type)
                .status(Status.SKIPPED)
                .timingMs(0L)
                .build();
    }
}
