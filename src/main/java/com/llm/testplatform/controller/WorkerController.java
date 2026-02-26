package com.llm.testplatform.controller;

import com.llm.testplatform.model.Worker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Worker API 控制器
 */
@RestController
@RequestMapping("/api/workers")
@Slf4j
public class WorkerController {

    /**
     * 获取所有可用的 Worker
     */
    @GetMapping
    public ResponseEntity<?> getWorkers() {
        try {
            // 模拟返回一些 worker 信息
            // 实际应该从数据库或注册中心获取
            List<Map<String, Object>> workers = Arrays.asList(
                    Map.of(
                            "id", UUID.randomUUID().toString(),
                            "name", "Worker-1",
                            "host", "localhost",
                            "port", 9090,
                            "status", "ONLINE",
                            "capacity", 5,
                            "runningTasks", 2,
                            "lastHeartbeat", LocalDateTime.now()
                    ),
                    Map.of(
                            "id", UUID.randomUUID().toString(),
                            "name", "Worker-2",
                            "host", "localhost",
                            "port", 9091,
                            "status", "ONLINE",
                            "capacity", 5,
                            "runningTasks", 1,
                            "lastHeartbeat", LocalDateTime.now()
                    ),
                    Map.of(
                            "id", UUID.randomUUID().toString(),
                            "name", "Worker-3",
                            "host", "localhost",
                            "port", 9092,
                            "status", "OFFLINE",
                            "capacity", 5,
                            "runningTasks", 0,
                            "lastHeartbeat", LocalDateTime.now().minusHours(1)
                    )
            );

            log.info("获取 Worker 列表: 共 {} 个", workers.size());
            return ResponseEntity.ok(workers);
        } catch (Exception e) {
            log.error("获取 Worker 列表异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取在线的 Worker
     */
    @GetMapping("/online")
    public ResponseEntity<?> getOnlineWorkers() {
        try {
            List<Map<String, Object>> workers = Arrays.asList(
                    Map.of(
                            "id", UUID.randomUUID().toString(),
                            "name", "Worker-1",
                            "host", "localhost",
                            "port", 9090,
                            "status", "ONLINE",
                            "capacity", 5,
                            "runningTasks", 2
                    ),
                    Map.of(
                            "id", UUID.randomUUID().toString(),
                            "name", "Worker-2",
                            "host", "localhost",
                            "port", 9091,
                            "status", "ONLINE",
                            "capacity", 5,
                            "runningTasks", 1
                    )
            );

            log.info("获取在线 Worker 列表: 共 {} 个", workers.size());
            return ResponseEntity.ok(workers);
        } catch (Exception e) {
            log.error("获取在线 Worker 列表异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取单个 Worker 的详情
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> getWorker(@PathVariable String id) {
        try {
            Map<String, Object> worker = Map.of(
                    "id", id,
                    "name", "Worker-1",
                    "host", "localhost",
                    "port", 9090,
                    "status", "ONLINE",
                    "capacity", 5,
                    "runningTasks", 2,
                    "lastHeartbeat", LocalDateTime.now()
            );

            log.info("获取 Worker 详情: workerId={}", id);
            return ResponseEntity.ok(worker);
        } catch (Exception e) {
            log.error("获取 Worker 详情异常: workerId={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
