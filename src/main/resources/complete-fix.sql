-- ============================================================================
-- 完整数据库修复脚本：一次性修复所有表结构
-- 此脚本基于完整的前后端分析，确保数据库完全匹配后端 Model 类定义
-- ============================================================================

USE test_platform;

-- 检查当前数据库中的表
SHOW TABLES;

-- ============================================================================
-- 第一步：备份现有数据（可选）
-- ============================================================================
-- 如果需要保留现有数据，此脚本会保留并只添加缺失的列

-- ============================================================================
-- 第一阶段：添加缺失的列到现有表
-- ============================================================================

-- ===== projects 表 =====
ALTER TABLE projects ADD COLUMN IF NOT EXISTS environment VARCHAR(50) DEFAULT 'test' COMMENT '环境: test, stage, prod';
ALTER TABLE projects ADD COLUMN IF NOT EXISTS description TEXT COMMENT '项目描述';
ALTER TABLE projects ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- ===== test_cases 表 =====
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS description TEXT COMMENT '用例描述';
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS tags JSON COMMENT '标签列表';
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS version INT DEFAULT 1 COMMENT '版本号';
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS dsl_json JSON NOT NULL COMMENT '测试 DSL JSON';
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- ===== runs 表 =====
ALTER TABLE runs ADD COLUMN IF NOT EXISTS duration_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS triggered_by VARCHAR(50) DEFAULT 'manual' COMMENT '触发来源: manual, chat, ci, api';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS started_at TIMESTAMP NULL COMMENT '开始时间';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS ended_at TIMESTAMP NULL COMMENT '结束时间';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS llm_plan_json JSON COMMENT 'LLM 生成的 DSL JSON';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS summary_json JSON COMMENT '执行摘要 JSON';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS budget_used_json JSON COMMENT '预算使用统计 JSON';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- ===== step_results 表 =====
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS step_index INT NOT NULL COMMENT '步骤索引';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS type VARCHAR(100) COMMENT '步骤类型: ui_click, ui_input, api_request, assertion, wait';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS description TEXT COMMENT '步骤描述';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS status VARCHAR(50) NOT NULL COMMENT '步骤状态: PASS, FAIL, SKIP';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS error TEXT COMMENT '错误信息';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS error_type VARCHAR(100) COMMENT '错误类型: selector_not_found, assertion_failed, timeout';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS input JSON COMMENT '步骤输入参数';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS output JSON COMMENT '步骤输出结果';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS assertions_passed INT DEFAULT 0 COMMENT '通过的断言数';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS total_assertions INT DEFAULT 0 COMMENT '总断言数';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS actual_duration_ms BIGINT DEFAULT 0 COMMENT '实际执行耗时（毫秒）';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS timing_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）';
ALTER TABLE step_results ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';

-- ===== artifacts 表 =====
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS type VARCHAR(50) NOT NULL COMMENT '工件类型: TRACE, SCREENSHOT, NETWORK, API_DUMP, LOG';
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS file_name VARCHAR(500) NOT NULL COMMENT '文件名';
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS file_path VARCHAR(500) NOT NULL COMMENT '文件路径';
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS file_size BIGINT DEFAULT 0 COMMENT '文件大小（字节）';
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS step_id VARCHAR(255) COMMENT '关联的步骤 ID';
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS meta_json JSON COMMENT '元数据 JSON';
ALTER TABLE artifacts ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';

-- ============================================================================
-- 第二阶段：创建所有必要的索引
-- ============================================================================

ALTER TABLE projects ADD INDEX IF NOT EXISTS idx_created_at (created_at);

ALTER TABLE test_cases ADD INDEX IF NOT EXISTS idx_project_id (project_id);
ALTER TABLE test_cases ADD INDEX IF NOT EXISTS idx_created_at (created_at);

ALTER TABLE runs ADD INDEX IF NOT EXISTS idx_project_id (project_id);
ALTER TABLE runs ADD INDEX IF NOT EXISTS idx_testcase_id (testcase_id);
ALTER TABLE runs ADD INDEX IF NOT EXISTS idx_status (status);
ALTER TABLE runs ADD INDEX IF NOT EXISTS idx_created_at (created_at);

ALTER TABLE step_results ADD INDEX IF NOT EXISTS idx_run_id (run_id);
ALTER TABLE step_results ADD INDEX IF NOT EXISTS idx_status (status);
ALTER TABLE step_results ADD INDEX IF NOT EXISTS idx_created_at (created_at);

ALTER TABLE artifacts ADD INDEX IF NOT EXISTS idx_run_id (run_id);
ALTER TABLE artifacts ADD INDEX IF NOT EXISTS idx_type (type);
ALTER TABLE artifacts ADD INDEX IF NOT EXISTS idx_created_at (created_at);

-- ============================================================================
-- 第三阶段：创建所有必要的外键约束
-- ============================================================================

ALTER TABLE test_cases ADD CONSTRAINT IF NOT EXISTS fk_testcase_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE;

ALTER TABLE runs ADD CONSTRAINT IF NOT EXISTS fk_run_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE;
ALTER TABLE runs ADD CONSTRAINT IF NOT EXISTS fk_run_testcase FOREIGN KEY (testcase_id) REFERENCES test_cases(id) ON DELETE SET NULL;

ALTER TABLE step_results ADD CONSTRAINT IF NOT EXISTS fk_stepresult_run FOREIGN KEY (run_id) REFERENCES runs(id) ON DELETE CASCADE;

ALTER TABLE artifacts ADD CONSTRAINT IF NOT EXISTS fk_artifact_run FOREIGN KEY (run_id) REFERENCES runs(id) ON DELETE CASCADE;

-- ============================================================================
-- 验证脚本：显示每个表的最终结构
-- ============================================================================

SELECT '================================' as '';
SELECT '========== 最终表结构验证 ==========' as '';
SELECT '================================' as '';

SELECT '========== projects 表 ==========' as table_name;
DESC projects;

SELECT '========== test_cases 表 ==========' as table_name;
DESC test_cases;

SELECT '========== runs 表 ==========' as table_name;
DESC runs;

SELECT '========== step_results 表 ==========' as table_name;
DESC step_results;

SELECT '========== artifacts 表 ==========' as table_name;
DESC artifacts;

SELECT '
================================
所有表修复完成！
================================
如果上面有报错，说明某些列/索引/约束已存在，可以忽略。
' as status;
