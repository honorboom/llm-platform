# 系统管理 API 新增接口

## 概览

为了支持前端的系统监控功能，新增了 SystemController 用于提供系统状态和队列管理接口。

## 新增接口

### 1. 获取队列统计信息

**端点**: `GET /api/system/queue/stats`

**说明**: 获取 Redis 队列中待处理的运行任务数量

**响应示例**:
```json
{
  "queueName": "test-runs",
  "pendingRuns": 5,
  "status": "有待处理任务",
  "timestamp": 1707560000000
}
```

### 2. 获取 Worker 状态

**端点**: `GET /api/system/workers`

**说明**: 获取异步 Worker 线程的运行状态和队列信息

**响应示例**:
```json
{
  "workerName": "test-platform-worker",
  "status": "running",
  "description": "异步测试执行 Worker",
  "queueName": "test-runs",
  "pendingTasks": 3,
  "timestamp": 1707560000000
}
```

### 3. 系统健康检查

**端点**: `GET /api/system/health`

**说明**: 检查系统各模块的运行状态

**响应示例**:
```json
{
  "status": "UP",
  "timestamp": 1707560000000,
  "services": {
    "database": "UP",
    "redis": "UP",
    "worker": "UP"
  }
}
```

## 使用场景

### 前端显示系统状态
```javascript
// 获取队列中的待处理任务数
fetch('http://localhost:8081/api/system/queue/stats')
  .then(res => res.json())
  .then(data => {
    console.log(`待处理任务: ${data.pendingRuns}`);
  });

// 获取 Worker 运行状态
fetch('http://localhost:8081/api/system/workers')
  .then(res => res.json())
  .then(data => {
    console.log(`Worker 状态: ${data.status}`);
  });
```

### 系统监控仪表板
可以定期调用这些接口，在前端显示：
- 当前队列中的任务数
- Worker 线程是否活跃
- 整体系统健康状态

## 完整的系统 API 列表

| 接口 | 方法 | 功能 |
|------|------|------|
| `/api/system/queue/stats` | GET | 队列统计 |
| `/api/system/workers` | GET | Worker 状态 |
| `/api/system/health` | GET | 系统健康检查 |

---

**版本**: v0.1.0-SNAPSHOT
**更新时间**: 2024-02-11
