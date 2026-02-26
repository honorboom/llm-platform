package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Worker 实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Worker {
    private String id;
    private String name;
    private String host;
    private Integer port;
    private WorkerStatus status; // ONLINE, OFFLINE, BUSY
    private Integer capacity; // 可并行执行的任务数
    private Integer runningTasks; // 当前运行的任务数
    private LocalDateTime lastHeartbeat;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public enum WorkerStatus {
        ONLINE, OFFLINE, BUSY
    }
}
