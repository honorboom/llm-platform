# 前后端数据模型完整修复指南

## 📋 修复总结

本指南涵盖了项目中前后端数据模型的完整分析和修复，确保数据库、后端Model、Mapper XML和前端Type完全对齐。

---

## ✅ 已执行的修复

### 1. 前端类型定义修复
**文件**: `frontend/src/types/index.ts`

#### StepResult 接口 - 统一使用驼峰命名
**修改项**:
- `step_index` → `stepIndex`
- `error_type` → `errorType`
- `total_assertions` → `totalAssertions`
- `actual_duration_ms` → `actualDurationMs`
- 新增: `timingMs?: number` (可选)

**原因**: 与后端 Model 类的 Java 字段名保持一致（驼峰命名法）

#### Artifact 接口 - 统一使用驼峰命名
**修改项**:
- `file_name` → `fileName`
- `file_path` → `filePath`
- `file_size` → `fileSize`
- `step_id` → `stepId`

**原因**: 与后端 Model 类的 Java 字段名保持一致（驼峰命名法）

---

## 🗄️ 需要执行的数据库操作

### 执行完整的数据库修复脚本

**脚本位置**: `src/main/resources/complete-fix.sql`

这个脚本会：
1. ✅ 为所有表添加缺失的列
2. ✅ 创建所有必要的索引
3. ✅ 创建所有必要的外键约束
4. ✅ 验证最终的表结构

**执行命令**:
```bash
mysql -u root -p757888 test_platform < src/main/resources/complete-fix.sql
```

或者在 MySQL 客户端中直接执行文件内容。

### 修复涵盖的表和列

#### projects 表
```sql
ALTER TABLE projects ADD COLUMN environment VARCHAR(50) DEFAULT 'test';
ALTER TABLE projects ADD COLUMN description TEXT;
ALTER TABLE projects ADD COLUMN updated_at TIMESTAMP;
```

#### test_cases 表
```sql
ALTER TABLE test_cases ADD COLUMN description TEXT;
ALTER TABLE test_cases ADD COLUMN tags JSON;
ALTER TABLE test_cases ADD COLUMN version INT;
ALTER TABLE test_cases ADD COLUMN dsl_json JSON;
ALTER TABLE test_cases ADD COLUMN created_at TIMESTAMP;
ALTER TABLE test_cases ADD COLUMN updated_at TIMESTAMP;
```

#### runs 表
```sql
ALTER TABLE runs ADD COLUMN duration_ms BIGINT;
ALTER TABLE runs ADD COLUMN triggered_by VARCHAR(50);
ALTER TABLE runs ADD COLUMN started_at TIMESTAMP;
ALTER TABLE runs ADD COLUMN ended_at TIMESTAMP;
ALTER TABLE runs ADD COLUMN llm_plan_json JSON;
ALTER TABLE runs ADD COLUMN summary_json JSON;
ALTER TABLE runs ADD COLUMN budget_used_json JSON;
ALTER TABLE runs ADD COLUMN created_at TIMESTAMP;
ALTER TABLE runs ADD COLUMN updated_at TIMESTAMP;
```

#### step_results 表
```sql
ALTER TABLE step_results ADD COLUMN step_index INT;
ALTER TABLE step_results ADD COLUMN type VARCHAR(100);
ALTER TABLE step_results ADD COLUMN description TEXT;
ALTER TABLE step_results ADD COLUMN status VARCHAR(50);
ALTER TABLE step_results ADD COLUMN error TEXT;
ALTER TABLE step_results ADD COLUMN error_type VARCHAR(100);
ALTER TABLE step_results ADD COLUMN input JSON;
ALTER TABLE step_results ADD COLUMN output JSON;
ALTER TABLE step_results ADD COLUMN assertions_passed INT;
ALTER TABLE step_results ADD COLUMN total_assertions INT;
ALTER TABLE step_results ADD COLUMN actual_duration_ms BIGINT;
ALTER TABLE step_results ADD COLUMN timing_ms BIGINT;
ALTER TABLE step_results ADD COLUMN created_at TIMESTAMP;
```

#### artifacts 表
```sql
ALTER TABLE artifacts ADD COLUMN type VARCHAR(50);
ALTER TABLE artifacts ADD COLUMN file_name VARCHAR(500);
ALTER TABLE artifacts ADD COLUMN file_path VARCHAR(500);
ALTER TABLE artifacts ADD COLUMN file_size BIGINT;
ALTER TABLE artifacts ADD COLUMN step_id VARCHAR(255);
ALTER TABLE artifacts ADD COLUMN meta_json JSON;
ALTER TABLE artifacts ADD COLUMN created_at TIMESTAMP;
```

---

## 🔄 前后端数据流映射

### 命名转换规则

**数据库列 → Java Model → JSON/前端类型**

MyBatis 会自动进行下列转换：
- 数据库: `project_id` → Java: `projectId` → JSON: `projectId`
- 数据库: `base_url` → Java: `baseUrl` → JSON: `baseUrl`
- 数据库: `allowed_domains` → Java: `allowedDomains` → JSON: `allowedDomains`

**前端 TypeScript**使用驼峰命名，与 JSON 格式一致：
```typescript
interface Project {
  projectId: string
  baseUrl: string
  allowedDomains: string[]
}
```

---

## 📊 完整的字段对应表

### Project (项目)

| 数据库列 | 后端Model字段 | 前端Type字段 | 类型 | 备注 |
|---------|--------------|------------|------|------|
| id | id | id | String | UUID |
| name | name | name | String | 项目名称 |
| base_url | baseUrl | baseUrl | String | 项目URL |
| allowed_domains | allowedDomains | allowedDomains | List<String> | JSON数组 |
| environment | environment | environment | String | test/stage/prod |
| description | description | description | String | 项目描述 |
| created_at | createdAt | createdAt | LocalDateTime | 创建时间 |
| updated_at | updatedAt | updatedAt | LocalDateTime | 更新时间 |

### TestCase (测试用例)

| 数据库列 | 后端Model字段 | 前端Type字段 | 类型 | 备注 |
|---------|--------------|------------|------|------|
| id | id | id | String | UUID |
| project_id | projectId | projectId | String | 项目ID |
| name | name | name | String | 用例名称 |
| description | description | description | String | 用例描述 |
| tags | tags | tags | List<String> | JSON数组 |
| version | version | version | Integer | 版本号 |
| dsl_json | dslJson | dslJson | String | DSL JSON字符串 |
| created_at | createdAt | createdAt | LocalDateTime | 创建时间 |
| updated_at | updatedAt | updatedAt | LocalDateTime | 更新时间 |

### Run (测试运行)

| 数据库列 | 后端Model字段 | 前端Type字段 | 类型 | 备注 |
|---------|--------------|------------|------|------|
| id | id | id | String | UUID |
| project_id | projectId | projectId | String | 项目ID |
| testcase_id | testcaseId | testcaseId | String | 用例ID |
| status | status | status | Enum | QUEUED/RUNNING/DONE/ERROR |
| result | result | result | Enum | PASS/FAIL/ERROR |
| duration_ms | durationMs | durationMs | Long | 耗时毫秒 |
| triggered_by | triggeredBy | triggeredBy | String | manual/chat/ci/api |
| started_at | startedAt | startedAt | LocalDateTime | 开始时间 |
| ended_at | endedAt | endedAt | LocalDateTime | 结束时间 |
| llm_plan_json | llmPlanJson | llmPlanJson | String | LLM DSL |
| summary_json | summaryJson | summaryJson | String | 摘要 |
| budget_used_json | budgetUsedJson | budgetUsedJson | String | 预算 |
| created_at | createdAt | createdAt | LocalDateTime | 创建时间 |
| updated_at | updatedAt | updatedAt | LocalDateTime | 更新时间 |

### StepResult (步骤结果) ✅ 已修复

| 数据库列 | 后端Model字段 | 前端Type字段 | 类型 | 备注 |
|---------|--------------|------------|------|------|
| id | id | id | String | UUID |
| run_id | runId | runId | String | 运行ID |
| step_id | stepId | stepId | String | 步骤ID |
| step_index | stepIndex | **stepIndex** | Integer | ✅ 已修复 |
| type | type | type | String | 步骤类型 |
| description | description | description | String | 步骤描述 |
| status | status | status | Enum | PASS/FAIL/SKIP |
| error | error | error | String | 错误信息 |
| error_type | errorType | **errorType** | String | ✅ 已修复 |
| input | input | input | JsonNode | 步骤输入 |
| output | output | output | JsonNode | 步骤输出 |
| assertions_passed | assertionsPassed | **assertionsPassed** | Integer | ✅ 已修复 |
| total_assertions | totalAssertions | **totalAssertions** | Integer | ✅ 已修复 |
| actual_duration_ms | actualDurationMs | **actualDurationMs** | Long | ✅ 已修复 |
| timing_ms | timingMs | **timingMs** | Long | ✅ 已修复 |
| created_at | createdAt | createdAt | LocalDateTime | 创建时间 |

### Artifact (工件) ✅ 已修复

| 数据库列 | 后端Model字段 | 前端Type字段 | 类型 | 备注 |
|---------|--------------|------------|------|------|
| id | id | id | String | UUID |
| run_id | runId | runId | String | 运行ID |
| type | type | type | Enum | TRACE/SCREENSHOT等 |
| file_name | fileName | **fileName** | String | ✅ 已修复 |
| file_path | filePath | **filePath** | String | ✅ 已修复 |
| file_size | fileSize | **fileSize** | Long | ✅ 已修复 |
| step_id | stepId | **stepId** | String | ✅ 已修复 |
| meta_json | metaJson | metaJson | String | 元数据 |
| created_at | createdAt | createdAt | LocalDateTime | 创建时间 |

---

## 🚀 实施步骤

### 第1步：执行数据库修复
```bash
# 在项目根目录执行
mysql -u root -p757888 test_platform < src/main/resources/complete-fix.sql
```

验证修复结果：
```sql
USE test_platform;
DESC projects;
DESC test_cases;
DESC runs;
DESC step_results;
DESC artifacts;
```

### 第2步：重新编译后端
```bash
mvn clean package
```

### 第3步：重启应用

后端应用会自动重新启动并使用修复后的数据库结构。

### 第4步：验证前端
前端已更新类型定义，确保：
- StepResult 接口使用 `stepIndex`、`errorType` 等驼峰命名
- Artifact 接口使用 `fileName`、`filePath` 等驼峰命名

前端将自动序列化/反序列化数据为这些新的字段名。

---

## ⚠️ 注意事项

1. **IF NOT EXISTS 兼容性**: `complete-fix.sql` 使用了 `IF NOT EXISTS` 语句
   - 如果某些版本的 MySQL 不支持，可能会报错
   - 可以安全地忽略"Duplicate column"的错误

2. **现有数据**: 脚本会保留所有现有数据
   - 新列会使用默认值
   - 不会删除任何现有的列或数据

3. **MyBatis 驼峰转换**: 确保 `application.yml` 中配置了：
   ```yaml
   mybatis:
     configuration:
       map-underscore-to-camel-case: true
   ```

---

## 📝 总结

✅ **已完成**:
- 前端类型定义完全修复
- 命名约定统一为驼峰法
- StepResult 和 Artifact 接口对齐

⏳ **需要执行**:
- 运行 `complete-fix.sql` 数据库修复脚本
- 重新编译后端 (`mvn clean package`)
- 重启应用

执行完成后，整个系统的数据流应该完全对齐：**数据库 ↔ MyBatis ↔ 后端Model ↔ JSON ↔ 前端Type**

---

## 📞 遇到问题？

如果执行过程中遇到以下错误，可以这样处理：

**错误**: `Unknown column 'xxx' in 'field list'`
- **原因**: 数据库列缺失
- **解决**: 运行 `complete-fix.sql` 脚本

**错误**: `Duplicate column name 'xxx'`
- **原因**: 列已存在
- **解决**: 可以忽略，继续执行脚本

**错误**: JSON 数据格式错误
- **原因**: 前端发送的 JSON 格式不匹配
- **解决**: 检查前端类型定义是否已更新

