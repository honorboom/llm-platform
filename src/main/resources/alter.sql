-- 补充SQL脚本：为现有表添加缺失的列
-- 此脚本用于修复已存在的表，添加init.sql中定义但表中不存在的列
-- 注意：如果列已存在会报错 1060，可忽略

USE test_platform;

-- ===================== test_cases 表补充 =====================
ALTER TABLE test_cases ADD COLUMN description TEXT COMMENT '用例描述';
ALTER TABLE test_cases ADD COLUMN version INT DEFAULT 1 COMMENT '版本号';
ALTER TABLE test_cases ADD COLUMN dsl_json JSON NOT NULL COMMENT '测试 DSL JSON';
ALTER TABLE test_cases ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';
ALTER TABLE test_cases ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- ===================== runs 表补充 =====================
ALTER TABLE runs ADD COLUMN duration_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）';
ALTER TABLE runs ADD COLUMN triggered_by VARCHAR(50) DEFAULT 'manual' COMMENT '触发来源: manual, chat, ci, api';
ALTER TABLE runs ADD COLUMN started_at TIMESTAMP NULL COMMENT '开始时间';
ALTER TABLE runs ADD COLUMN ended_at TIMESTAMP NULL COMMENT '结束时间';
ALTER TABLE runs ADD COLUMN llm_plan_json JSON COMMENT 'LLM 生成的 DSL JSON';
ALTER TABLE runs ADD COLUMN summary_json JSON COMMENT '执行摘要 JSON';
ALTER TABLE runs ADD COLUMN budget_used_json JSON COMMENT '预算使用统计 JSON';
ALTER TABLE runs ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';
ALTER TABLE runs ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- ===================== step_results 表补充 =====================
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

-- ===================== artifacts 表补充 =====================
ALTER TABLE artifacts ADD COLUMN type VARCHAR(50) NOT NULL COMMENT '工件类型: TRACE, SCREENSHOT, NETWORK, API_DUMP, LOG';
ALTER TABLE artifacts ADD COLUMN file_name VARCHAR(500) NOT NULL COMMENT '文件名';
ALTER TABLE artifacts ADD COLUMN file_path VARCHAR(500) NOT NULL COMMENT '文件路径';
ALTER TABLE artifacts ADD COLUMN file_size BIGINT DEFAULT 0 COMMENT '文件大小（字节）';
ALTER TABLE artifacts ADD COLUMN step_id VARCHAR(255) COMMENT '关联的步骤 ID';
ALTER TABLE artifacts ADD COLUMN meta_json JSON COMMENT '元数据 JSON';
ALTER TABLE artifacts ADD COLUMN created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间';

-- ===================== projects 表补充 =====================
ALTER TABLE projects ADD COLUMN environment VARCHAR(50) DEFAULT 'test' COMMENT '环境: test, stage, prod';
ALTER TABLE projects ADD COLUMN description TEXT COMMENT '项目描述';
ALTER TABLE projects ADD COLUMN urls JSON COMMENT '项目配置的URL列表（用于自动分析页面快照）';
ALTER TABLE projects ADD COLUMN updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- ===================== chat_sessions 表创建 =====================
CREATE TABLE IF NOT EXISTS chat_sessions (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  project_id VARCHAR(36) NOT NULL COMMENT '项目 ID',
  title VARCHAR(255) COMMENT '会话标题',
  description TEXT COMMENT '会话描述',
  message_count INT DEFAULT 0 COMMENT '消息总数',
  last_message_at TIMESTAMP NULL COMMENT '最后消息时间',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX idx_project_id (project_id),
  INDEX idx_created_at (created_at),
  CONSTRAINT fk_chatsession_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='对话会话表';

-- ===================== chat_messages 表创建 =====================
CREATE TABLE IF NOT EXISTS chat_messages (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  session_id VARCHAR(36) NOT NULL COMMENT '会话 ID',
  role VARCHAR(50) NOT NULL COMMENT '发言者角色: user, assistant',
  content LONGTEXT NOT NULL COMMENT '消息内容',
  dsl_json JSON COMMENT '生成的 DSL JSON（如果有）',
  run_id VARCHAR(36) COMMENT '关联的运行 ID',
  testcase_id VARCHAR(36) COMMENT '关联的测试用例 ID',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  INDEX idx_session_id (session_id),
  INDEX idx_created_at (created_at),
  CONSTRAINT fk_chatmessage_session FOREIGN KEY (session_id) REFERENCES chat_sessions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='对话消息表';
