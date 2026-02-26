-- Recording → Harden 功能数据库迁移

USE test_platform;

-- 创建 recordings 表
CREATE TABLE IF NOT EXISTS recordings (
  id              VARCHAR(36) PRIMARY KEY    COMMENT 'recording_id UUID',
  project_id      VARCHAR(36) NOT NULL       COMMENT '项目 ID',
  name            VARCHAR(255) NOT NULL      COMMENT '录制名称',
  goal            TEXT                       COMMENT '用户意图/目标（Harden 时使用）',
  status          VARCHAR(50) NOT NULL DEFAULT 'RECORDING' COMMENT 'RECORDING/STOPPED/HARDENING/HARDENED/FAILED',
  target_url      VARCHAR(500) NOT NULL      COMMENT '录制起始 URL',

  trace_ref       VARCHAR(500)               COMMENT 'trace.zip 文件路径',
  har_ref         VARCHAR(500)               COMMENT 'HAR 文件路径',
  manifest_ref    VARCHAR(500)               COMMENT 'recording_manifest.json 路径',
  asset_dir       VARCHAR(500)               COMMENT '录制资产根目录',

  snapshot_ids    JSON                       COMMENT '关联的 snapshot_id 列表',

  plan_ir_ref     VARCHAR(500)               COMMENT 'Plan IR JSON 文件路径',
  test_id         VARCHAR(36)                COMMENT '加固产出的 test_case ID',
  plan_ir_hash    VARCHAR(80)                COMMENT 'Plan IR 的 SHA-256 hash',

  compiler_version VARCHAR(20) DEFAULT '1.0' COMMENT 'PlanIrCompiler 版本',
  prompt_version   VARCHAR(20) DEFAULT '1.0' COMMENT 'Harden Prompt 版本',
  prompt_hash      VARCHAR(80)               COMMENT 'Harden Prompt 的 SHA-256 hash',

  step_count      INT DEFAULT 0              COMMENT '录制步骤数',
  duration_ms     BIGINT DEFAULT 0           COMMENT '录制总时长（ms）',
  harden_duration_ms BIGINT DEFAULT 0        COMMENT 'AI 加固耗时（ms）',
  error_message   TEXT                       COMMENT '错误信息',

  started_at      TIMESTAMP NULL             COMMENT '录制开始时间',
  stopped_at      TIMESTAMP NULL             COMMENT '录制停止时间',
  hardened_at     TIMESTAMP NULL             COMMENT '加固完成时间',
  expires_at      TIMESTAMP NULL             COMMENT 'TTL 过期时间',
  created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

  INDEX idx_rec_project_id (project_id),
  INDEX idx_rec_status (status),
  INDEX idx_rec_test_id (test_id),
  INDEX idx_rec_expires_at (expires_at),
  INDEX idx_rec_created_at (created_at),
  CONSTRAINT fk_recording_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='录制记录表';

-- 扩展 test_cases 表
ALTER TABLE test_cases
  ADD COLUMN source_type VARCHAR(50) DEFAULT 'manual' COMMENT '来源: manual/chat/recording' AFTER version,
  ADD COLUMN recording_id VARCHAR(36) DEFAULT NULL COMMENT '来源录制 ID' AFTER source_type,
  ADD INDEX idx_tc_recording_id (recording_id);

-- 扩展 runs 表
ALTER TABLE runs
  ADD COLUMN recording_id VARCHAR(36) DEFAULT NULL COMMENT '关联录制 ID' AFTER testcase_id,
  ADD INDEX idx_run_recording_id (recording_id);
