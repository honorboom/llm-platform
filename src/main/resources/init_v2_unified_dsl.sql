-- ═══════════════════════════════════════════════
-- 统一 DSL 架构增量 DDL
-- 在现有 init.sql 基础上执行
-- ═══════════════════════════════════════════════

USE test_platform;

-- ───────────────────────────────────────────────
-- 1. 元素注册表
-- ───────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS element_registry (
    id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
    element_id VARCHAR(50) NOT NULL COMMENT '元素 ID，如 el-001，在同一 snapshot 内唯一',
    snapshot_id VARCHAR(36) NOT NULL COMMENT '关联的页面快照 ID',
    tag VARCHAR(50) COMMENT 'HTML 标签：input, button, select, a, textarea',
    role VARCHAR(50) COMMENT 'ARIA role：textbox, button, link, combobox',
    label VARCHAR(255) COMMENT '元素标签/名称（人类可读）',
    input_type VARCHAR(50) COMMENT 'input type：text, password, email, checkbox',
    visible BOOLEAN DEFAULT TRUE COMMENT '是否可见',
    required BOOLEAN DEFAULT FALSE COMMENT '是否必填',
    semantic_group VARCHAR(100) COMMENT '语义分组：login_form, nav_header',
    locator_chain JSON NOT NULL COMMENT 'Locator 链 JSON（按优先级排序的定位策略数组）',
    bounding_box JSON COMMENT '元素边界框 JSON',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_snapshot_element (snapshot_id, element_id),
    INDEX idx_snapshot_id (snapshot_id),
    INDEX idx_tag (tag),
    INDEX idx_label (label),
    CONSTRAINT fk_element_snapshot FOREIGN KEY (snapshot_id) REFERENCES page_snapshots(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='元素注册表';

-- ───────────────────────────────────────────────
-- 2. Workflow 执行记录表
-- ───────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS workflow_executions (
    id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
    project_id VARCHAR(36) NOT NULL COMMENT '项目 ID',
    run_id VARCHAR(36) COMMENT '关联的 run ID',
    workflow_dsl_hash VARCHAR(64) NOT NULL COMMENT 'Workflow DSL 的 SHA256 哈希（可复现性审计）',
    unified_dsl_json JSON NOT NULL COMMENT '完整的统一 DSL JSON（版本化存储）',
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING, RUNNING, COMPLETED, FAILED, ABORTED',
    current_stage VARCHAR(100) COMMENT '当前正在执行的 stage 名称',
    stage_results JSON COMMENT 'Stage 执行结果数组 JSON',
    variables_snapshot JSON COMMENT '运行时变量快照 JSON',
    total_stages INT DEFAULT 0 COMMENT '总 stage 数',
    completed_stages INT DEFAULT 0 COMMENT '已完成 stage 数',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    started_at TIMESTAMP NULL COMMENT '开始执行时间',
    completed_at TIMESTAMP NULL COMMENT '完成时间',
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    INDEX idx_project_id (project_id),
    INDEX idx_run_id (run_id),
    INDEX idx_status (status),
    INDEX idx_created_at (created_at),
    CONSTRAINT fk_workflow_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Workflow 执行记录表';

-- ───────────────────────────────────────────────
-- 3. 现有表增量修改
-- ───────────────────────────────────────────────

-- runs 表增加 workflow 关联和 DSL hash
ALTER TABLE runs ADD COLUMN IF NOT EXISTS workflow_execution_id VARCHAR(36) COMMENT '关联的 Workflow 执行 ID';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS unified_dsl_hash VARCHAR(64) COMMENT '统一 DSL 的 SHA256 哈希（可复现性）';
ALTER TABLE runs ADD COLUMN IF NOT EXISTS schema_version VARCHAR(10) DEFAULT '1.0' COMMENT 'DSL Schema 版本';

-- test_cases 表增加 schema_version
ALTER TABLE test_cases ADD COLUMN IF NOT EXISTS schema_version VARCHAR(10) DEFAULT '1.0' COMMENT 'DSL Schema 版本';
