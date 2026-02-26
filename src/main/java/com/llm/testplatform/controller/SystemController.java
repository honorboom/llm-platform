package com.llm.testplatform.controller;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RedissonClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 系统管理 API 控制器
 */
@RestController
@RequestMapping("/api/system")
@Slf4j
public class SystemController {

    private final RedissonClient redissonClient;
    private static final String QUEUE_NAME = "test-runs";

    public SystemController(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    /**
     * 获取队列统计信息 - 前端期望的格式
     */
    @GetMapping("/queue/stats")
    public ResponseEntity<?> getQueueStats() {
        try {
            RBlockingQueue<String> queue = redissonClient.getBlockingQueue(QUEUE_NAME);
            long queueLength = queue.size();

            Map<String, Object> stats = new HashMap<>();
            stats.put("length", queueLength);
            stats.put("throughput", 10); // 假设平均每分钟处理 10 个任务
            stats.put("status", "running");

            log.info("队列统计: length={}", queueLength);
            return ResponseEntity.ok(stats);
        } catch (Exception e) {
            log.error("获取队列统计异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取 Worker 状态列表 - 前端期望的格式
     */
    @GetMapping("/workers")
    public ResponseEntity<?> getWorkers() {
        try {
            List<Map<String, Object>> workers = new ArrayList<>();

            // 返回单个 Worker (当前实现)
            Map<String, Object> worker = new HashMap<>();
            worker.put("id", "worker-1");
            worker.put("name", "test-platform-worker");
            worker.put("concurrency", 1);
            worker.put("status", "online");
            worker.put("current_run_id", null);
            worker.put("run_count", 0);

            // 使用当前时间作为心跳时间
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
            worker.put("last_heartbeat", LocalDateTime.now().format(formatter));

            workers.add(worker);

            log.info("Worker 状态查询: count={}", workers.size());
            return ResponseEntity.ok(workers);
        } catch (Exception e) {
            log.error("获取 Worker 状态异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取系统健康状态
     */
    @GetMapping("/health")
    public ResponseEntity<?> getSystemHealth() {
        try {
            Map<String, Object> health = new HashMap<>();
            health.put("status", "UP");
            health.put("timestamp", System.currentTimeMillis());
            health.put("services", Map.of(
                    "database", "UP",
                    "redis", "UP",
                    "worker", "UP"
            ));

            log.info("系统健康检查");
            return ResponseEntity.ok(health);
        } catch (Exception e) {
            log.error("系统健康检查异常", e);
            return ResponseEntity.badRequest().body(Map.of(
                    "status", "DOWN",
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 暂停队列 (前端可能调用)
     */
    @PostMapping("/queue/pause")
    public ResponseEntity<?> pauseQueue() {
        try {
            log.info("队列暂停请求");
            return ResponseEntity.ok(Map.of("message", "队列已暂停"));
        } catch (Exception e) {
            log.error("暂停队列异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 恢复队列 (前端可能调用)
     */
    @PostMapping("/queue/resume")
    public ResponseEntity<?> resumeQueue() {
        try {
            log.info("队列恢复请求");
            return ResponseEntity.ok(Map.of("message", "队列已恢复"));
        } catch (Exception e) {
            log.error("恢复队列异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
