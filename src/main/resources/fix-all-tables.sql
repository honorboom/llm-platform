-- ============================================================================
-- 数据库修复脚本：为所有表添加缺失的列
-- 此脚本逐个添加列（避免使用 IF NOT EXISTS 以兼容所有 MySQL 版本）
-- 如果列已存在会报错，使用 -- 注释掉相应的行并重新执行
-- ============================================================================

USE test_platform;

-- ============================================================================
-- 1. 修复 test_cases 表
-- ============================================================================

-- 检查表结构
SELECT '======== test_cases 表修复开始 ========' as info;
DESC test_cases;

-- 添加缺失的列
ALTER TABLE test_cases ADD COLUMN description TEXT COMMENT '用例描述';
ALTER TABLE test_cases ADD COLUMN tags JSON COMMENT '标签列表';
ALTER TABLE test_cases ADD COLUMN version INT DEFAULT 1 COMMENT '版本号';
ALTER TABLE test_cases ADD COLUMN dsl_json JSON NOT NULL COMMENT '测试 DSL JSON';
ALTER TABLE test_cases ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';
ALTER TABLE test_cases ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- 创建索引
ALTER TABLE test_cases ADD INDEX idx_project_id (project_id);
ALTER TABLE test_cases ADD INDEX idx_created_at (created_at);

-- 创建外键
ALTER TABLE test_cases ADD CONSTRAINT fk_testcase_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE;

SELECT '======== test_cases 表修复完成 ========' as info;
DESC test_cases;

-- ============================================================================
-- 2. 修复 runs 表
-- ============================================================================

SELECT '======== runs 表修复开始 ========' as info;
DESC runs;

-- 添加缺失的列
ALTER TABLE runs ADD COLUMN duration_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）';
ALTER TABLE runs ADD COLUMN triggered_by VARCHAR(50) DEFAULT 'manual' COMMENT '触发来源: manual, chat, ci, api';
ALTER TABLE runs ADD COLUMN started_at TIMESTAMP NULL COMMENT '开始时间';
ALTER TABLE runs ADD COLUMN ended_at TIMESTAMP NULL COMMENT '结束时间';
ALTER TABLE runs ADD COLUMN llm_plan_json JSON COMMENT 'LLM 生成的 DSL JSON';
ALTER TABLE runs ADD COLUMN summary_json JSON COMMENT '执行摘要 JSON';
ALTER TABLE runs ADD COLUMN budget_used_json JSON COMMENT '预算使用统计 JSON';
ALTER TABLE runs ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';
ALTER TABLE runs ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- 创建索引
ALTER TABLE runs ADD INDEX idx_project_id (project_id);
ALTER TABLE runs ADD INDEX idx_testcase_id (testcase_id);
ALTER TABLE runs ADD INDEX idx_status (status);
ALTER TABLE runs ADD INDEX idx_created_at (created_at);

-- 创建外键
ALTER TABLE runs ADD CONSTRAINT fk_run_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE;
ALTER TABLE runs ADD CONSTRAINT fk_run_testcase FOREIGN KEY (testcase_id) REFERENCES test_cases(id) ON DELETE SET NULL;

SELECT '======== runs 表修复完成 ========' as info;
DESC runs;

-- ============================================================================
-- 3. 修复 step_results 表
-- ============================================================================

SELECT '======== step_results 表修复开始 ========' as info;
DESC step_results;

-- 添加缺失的列
ALTER TABLE step_results ADD COLUMN step_index INT NOT NULL COMMENT '步骤索引';
ALTER TABLE step_results ADD COLUMN type VARCHAR(100) COMMENT '步骤类型: ui_click, ui_input, api_request, assertion, wait';
ALTER TABLE step_results ADD COLUMN description TEXT COMMENT '步骤描述';
ALTER TABLE step_results ADD COLUMN status VARCHAR(50) NOT NULL COMMENT '步骤状态: PASS, FAIL, SKIP';
ALTER TABLE step_results ADD COLUMN error TEXT COMMENT '错误信息';
ALTER TABLE step_results ADD COLUMN error_type VARCHAR(100) COMMENT '错误类型: selector_not_found, assertion_failed, timeout';
ALTER TABLE step_results ADD COLUMN input JSON COMMENT '步骤输入参数';
ALTER TABLE step_results ADD COLUMN output JSON COMMENT '步骤输出结果';
ALTER TABLE step_results ADD COLUMN assertions_passed INT DEFAULT 0 COMMENT '通过的断言数';
ALTER TABLE step_results ADD COLUMN total_assertions INT DEFAULT 0 COMMENT '总断言数';
ALTER TABLE step_results ADD COLUMN actual_duration_ms BIGINT DEFAULT 0 COMMENT '实际执行耗时（毫秒）';
ALTER TABLE step_results ADD COLUMN timing_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）';
ALTER TABLE step_results ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';

-- 创建索引
ALTER TABLE step_results ADD INDEX idx_run_id (run_id);
ALTER TABLE step_results ADD INDEX idx_status (status);
ALTER TABLE step_results ADD INDEX idx_created_at (created_at);

-- 创建外键
ALTER TABLE step_results ADD CONSTRAINT fk_stepresult_run FOREIGN KEY (run_id) REFERENCES runs(id) ON DELETE CASCADE;

SELECT '======== step_results 表修复完成 ========' as info;
DESC step_results;

-- ============================================================================
-- 4. 修复 artifacts 表
-- ============================================================================

SELECT '======== artifacts 表修复开始 ========' as info;
DESC artifacts;

-- 添加缺失的列
ALTER TABLE artifacts ADD COLUMN type VARCHAR(50) NOT NULL COMMENT '工件类型: TRACE, SCREENSHOT, NETWORK, API_DUMP, LOG';
ALTER TABLE artifacts ADD COLUMN file_name VARCHAR(500) NOT NULL COMMENT '文件名';
ALTER TABLE artifacts ADD COLUMN file_path VARCHAR(500) NOT NULL COMMENT '文件路径';
ALTER TABLE artifacts ADD COLUMN file_size BIGINT DEFAULT 0 COMMENT '文件大小（字节）';
ALTER TABLE artifacts ADD COLUMN step_id VARCHAR(255) COMMENT '关联的步骤 ID';
ALTER TABLE artifacts ADD COLUMN meta_json JSON COMMENT '元数据 JSON';
ALTER TABLE artifacts ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';

-- 创建索引
ALTER TABLE artifacts ADD INDEX idx_run_id (run_id);
ALTER TABLE artifacts ADD INDEX idx_type (type);
ALTER TABLE artifacts ADD INDEX idx_created_at (created_at);

-- 创建外键
ALTER TABLE artifacts ADD CONSTRAINT fk_artifact_run FOREIGN KEY (run_id) REFERENCES runs(id) ON DELETE CASCADE;

SELECT '======== artifacts 表修复完成 ========' as info;
DESC artifacts;

-- ============================================================================
-- 5. 修复 projects 表（之前已部分修复，再次确认）
-- ============================================================================

SELECT '======== projects 表修复开始 ========' as info;
DESC projects;

-- 添加缺失的列（如果已存在会报错，可以忽略）
ALTER TABLE projects ADD COLUMN environment VARCHAR(50) DEFAULT 'test' COMMENT '环境: test, stage, prod';
ALTER TABLE projects ADD COLUMN description TEXT COMMENT '项目描述';
ALTER TABLE projects ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- 创建索引
ALTER TABLE projects ADD INDEX idx_created_at (created_at);

SELECT '======== projects 表修复完成 ========' as info;
DESC projects;

-- ============================================================================
-- 修复完成
-- ============================================================================

SELECT '
====================================================================
所有表修复完成！
====================================================================
如果上面有报错提示"Duplicate column name"或"Duplicate key name"，说明该列/索引已存在，可以忽略。

请验证每个表的结构都正确，然后重启应用程序。
====================================================================' as info;
