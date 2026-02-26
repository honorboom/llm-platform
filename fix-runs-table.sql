-- 快速修复脚本：添加 runs 表的所有缺失列
-- 针对已存在的 runs 表，逐个添加缺失的列

USE test_platform;

-- 检查 runs 表是否存在
SELECT 'runs 表存在' as status;

-- 添加缺失的列到 runs 表
-- 注意：ALTER TABLE ADD COLUMN IF NOT EXISTS 可能不支持所有MySQL版本，如果报错，请手动执行

ALTER TABLE runs ADD COLUMN duration_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）';

ALTER TABLE runs ADD COLUMN triggered_by VARCHAR(50) DEFAULT 'manual' COMMENT '触发来源: manual, chat, ci, api';

ALTER TABLE runs ADD COLUMN started_at TIMESTAMP NULL COMMENT '开始时间';

ALTER TABLE runs ADD COLUMN ended_at TIMESTAMP NULL COMMENT '结束时间';

ALTER TABLE runs ADD COLUMN llm_plan_json JSON COMMENT 'LLM 生成的 DSL JSON';

ALTER TABLE runs ADD COLUMN summary_json JSON COMMENT '执行摘要 JSON';

ALTER TABLE runs ADD COLUMN budget_used_json JSON COMMENT '预算使用统计 JSON';

ALTER TABLE runs ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';

ALTER TABLE runs ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- 添加索引
ALTER TABLE runs ADD INDEX idx_project_id (project_id);
ALTER TABLE runs ADD INDEX idx_testcase_id (testcase_id);
ALTER TABLE runs ADD INDEX idx_status (status);
ALTER TABLE runs ADD INDEX idx_created_at (created_at);

-- 添加外键约束
ALTER TABLE runs ADD CONSTRAINT fk_run_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE;
ALTER TABLE runs ADD CONSTRAINT fk_run_testcase FOREIGN KEY (testcase_id) REFERENCES test_cases(id) ON DELETE SET NULL;

-- 验证
DESC runs;
