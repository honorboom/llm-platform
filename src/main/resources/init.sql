-- LLM 测试平台数据库初始化脚本

-- 创建数据库
CREATE DATABASE IF NOT EXISTS test_platform CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE test_platform;

-- 创建 projects 表
CREATE TABLE IF NOT EXISTS projects (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  name VARCHAR(255) NOT NULL COMMENT '项目名称',
  base_url VARCHAR(500) NOT NULL COMMENT '项目基础 URL',
  allowed_domains JSON COMMENT '允许的域名列表',
  urls JSON COMMENT '项目配置的URL列表（用于自动分析页面快照）',
  environment VARCHAR(50) DEFAULT 'test' COMMENT '环境: test, stage, prod',
  description TEXT COMMENT '项目描述',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX idx_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='项目表';

-- 创建 test_cases 表
CREATE TABLE IF NOT EXISTS test_cases (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  project_id VARCHAR(36) COMMENT '项目 ID（可选）',
  name VARCHAR(255) NOT NULL COMMENT '测试用例名称',
  description TEXT COMMENT '用例描述',
  tags JSON COMMENT '标签列表',
  version INT DEFAULT 1 COMMENT '版本号',
  dsl_json JSON NOT NULL COMMENT '测试 DSL JSON',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX idx_project_id (project_id),
  INDEX idx_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='测试用例表';

-- 创建 runs 表
CREATE TABLE IF NOT EXISTS runs (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  project_id VARCHAR(36) NOT NULL COMMENT '项目 ID',
  testcase_id VARCHAR(36) COMMENT '测试用例 ID',
  status VARCHAR(50) NOT NULL DEFAULT 'QUEUED' COMMENT '运行状态: QUEUED, RUNNING, DONE, ERROR',
  result VARCHAR(50) COMMENT '运行结果: PASS, FAIL, ERROR',
  duration_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）',
  triggered_by VARCHAR(50) DEFAULT 'manual' COMMENT '触发来源: manual, chat, ci, api',
  started_at TIMESTAMP NULL COMMENT '开始时间',
  ended_at TIMESTAMP NULL COMMENT '结束时间',
  llm_plan_json JSON COMMENT 'LLM 生成的 DSL JSON',
  summary_json JSON COMMENT '执行摘要 JSON',
  budget_used_json JSON COMMENT '预算使用统计 JSON',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX idx_project_id (project_id),
  INDEX idx_testcase_id (testcase_id),
  INDEX idx_status (status),
  INDEX idx_created_at (created_at),
  CONSTRAINT fk_run_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE,
  CONSTRAINT fk_run_testcase FOREIGN KEY (testcase_id) REFERENCES test_cases(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='测试运行表';

-- 创建 step_results 表
CREATE TABLE IF NOT EXISTS step_results (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  run_id VARCHAR(36) NOT NULL COMMENT '运行 ID',
  step_id VARCHAR(255) NOT NULL COMMENT '步骤 ID',
  step_index INT NOT NULL COMMENT '步骤索引',
  type VARCHAR(100) COMMENT '步骤类型: ui_click, ui_input, api_request, assertion, wait',
  description TEXT COMMENT '步骤描述',
  status VARCHAR(50) NOT NULL COMMENT '步骤状态: PASS, FAIL, SKIP',
  error TEXT COMMENT '错误信息',
  error_type VARCHAR(100) COMMENT '错误类型: selector_not_found, assertion_failed, timeout',
  input JSON COMMENT '步骤输入参数',
  output JSON COMMENT '步骤输出结果',
  assertions_passed INT DEFAULT 0 COMMENT '通过的断言数',
  total_assertions INT DEFAULT 0 COMMENT '总断言数',
  actual_duration_ms BIGINT DEFAULT 0 COMMENT '实际执行耗时（毫秒）',
  timing_ms BIGINT DEFAULT 0 COMMENT '执行耗时（毫秒）',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  INDEX idx_run_id (run_id),
  INDEX idx_status (status),
  INDEX idx_created_at (created_at),
  CONSTRAINT fk_stepresult_run FOREIGN KEY (run_id) REFERENCES runs(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='步骤执行结果表';

-- 创建 artifacts 表
CREATE TABLE IF NOT EXISTS artifacts (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  run_id VARCHAR(36) NOT NULL COMMENT '运行 ID',
  type VARCHAR(50) NOT NULL COMMENT '工件类型: TRACE, SCREENSHOT, NETWORK, API_DUMP, LOG',
  file_name VARCHAR(500) NOT NULL COMMENT '文件名',
  file_path VARCHAR(500) NOT NULL COMMENT '文件路径',
  file_size BIGINT DEFAULT 0 COMMENT '文件大小（字节）',
  step_id VARCHAR(255) COMMENT '关联的步骤 ID',
  meta_json JSON COMMENT '元数据 JSON',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  INDEX idx_run_id (run_id),
  INDEX idx_type (type),
  INDEX idx_created_at (created_at),
  CONSTRAINT fk_artifact_run FOREIGN KEY (run_id) REFERENCES runs(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='工件表';

-- 创建 chat_sessions 表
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

-- 创建 chat_messages 表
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

-- 创建 page_snapshots 表：保存页面快照信息
CREATE TABLE IF NOT EXISTS page_snapshots (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  project_id VARCHAR(36) NOT NULL COMMENT '项目 ID',
  session_id VARCHAR(36) COMMENT '关联的对话会话 ID',
  url VARCHAR(500) NOT NULL COMMENT '页面 URL',
  url_hash VARCHAR(64) COMMENT 'URL 的 SHA256 哈希值（用于快速查找）',

  -- 页面基本信息
  title VARCHAR(500) COMMENT '页面标题',
  description TEXT COMMENT '页面描述',

  -- 页面结构信息
  page_structure LONGTEXT NOT NULL COMMENT '页面结构 JSON（DOM 树简化版）',

  -- 可交互元素列表
  interactive_elements LONGTEXT NOT NULL COMMENT '交互元素列表 JSON',

  -- 表单信息
  forms LONGTEXT COMMENT '表单列表 JSON',

  -- 导航链接
  navigation_links LONGTEXT COMMENT '导航链接列表 JSON',

  -- 页面元数据
  meta_info LONGTEXT COMMENT '页面元数据 JSON',

  -- 分析状态
  analysis_status VARCHAR(50) DEFAULT 'SUCCESS' COMMENT '分析状态: SUCCESS, PENDING, FAILED',
  analysis_error TEXT COMMENT '分析失败的错误信息',
  analysis_timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '分析时间',

  -- 版本管理
  version INT DEFAULT 1 COMMENT '版本号（重新分析时递增）',
  is_latest BOOLEAN DEFAULT true COMMENT '是否为最新版本',

  -- 统计信息
  total_elements INT DEFAULT 0 COMMENT '总元素数',
  form_count INT DEFAULT 0 COMMENT '表单数',
  link_count INT DEFAULT 0 COMMENT '链接数',

  -- 使用统计
  used_in_scripts INT DEFAULT 0 COMMENT '在测试脚本中使用的次数',
  last_used_at TIMESTAMP NULL COMMENT '最后使用时间',

  -- 截图
  screenshot_path VARCHAR(500) DEFAULT NULL COMMENT '快照截图 PNG 文件路径',

  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

  INDEX idx_project_id (project_id),
  INDEX idx_session_id (session_id),
  INDEX idx_url_hash (url_hash),
  INDEX idx_analysis_status (analysis_status),
  INDEX idx_created_at (created_at),
  CONSTRAINT fk_pagesnapshot_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE,
  CONSTRAINT fk_pagesnapshot_session FOREIGN KEY (session_id) REFERENCES chat_sessions(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='页面快照表';

-- 创建 page_snapshot_refs 表：页面快照引用关系（用于跟踪测试脚本中对页面的引用）
CREATE TABLE IF NOT EXISTS page_snapshot_refs (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  snapshot_id VARCHAR(36) NOT NULL COMMENT '页面快照 ID',
  chat_message_id VARCHAR(36) COMMENT '关联的对话消息 ID',
  run_id VARCHAR(36) COMMENT '关联的运行 ID',
  testcase_id VARCHAR(36) COMMENT '关联的测试用例 ID',
  ref_type VARCHAR(50) COMMENT '引用类型: message, run, testcase',
  element_ids LONGTEXT COMMENT '在此引用中使用的元素 ID 列表（JSON数组）',
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

  INDEX idx_snapshot_id (snapshot_id),
  INDEX idx_chat_message_id (chat_message_id),
  INDEX idx_run_id (run_id),
  CONSTRAINT fk_pagesnaphotref_snapshot FOREIGN KEY (snapshot_id) REFERENCES page_snapshots(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='页面快照引用关系表';

-- ═══════════════════════════════════════════════
-- 统一 DSL 架构表
-- ═══════════════════════════════════════════════

-- 创建 element_registry 表：元素注册表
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

-- 创建 workflow_executions 表：Workflow 执行记录表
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

-- 创建 recordings 表：录制记录表
CREATE TABLE IF NOT EXISTS recordings (
    id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
    project_id VARCHAR(36) COMMENT '项目 ID',
    name VARCHAR(255) COMMENT '录制名称',
    goal TEXT COMMENT '录制目标描述',
    status VARCHAR(50) NOT NULL DEFAULT 'RECORDING' COMMENT '状态: RECORDING, STOPPED, HARDENING, HARDENED, FAILED',
    target_url VARCHAR(500) COMMENT '目标 URL',

    -- 录制产物引用
    trace_ref VARCHAR(500) COMMENT 'Trace 文件引用',
    har_ref VARCHAR(500) COMMENT 'HAR 文件引用',
    manifest_ref VARCHAR(500) COMMENT 'Manifest 文件引用',
    asset_dir VARCHAR(500) COMMENT '资产目录',

    -- 快照
    snapshot_ids JSON COMMENT '关联的快照 ID 列表（JSON 数组）',

    -- 加固产物
    plan_ir_ref VARCHAR(500) COMMENT 'Plan IR 文件引用',
    test_id VARCHAR(36) COMMENT '生成的测试用例 ID',
    plan_ir_hash VARCHAR(100) COMMENT 'Plan IR 哈希值',

    -- 版本信息
    compiler_version VARCHAR(50) COMMENT '编译器版本',
    prompt_version VARCHAR(50) COMMENT 'Prompt 版本',
    prompt_hash VARCHAR(100) COMMENT 'Prompt 哈希值',

    -- 统计信息
    step_count INT COMMENT '用户操作步骤数',
    duration_ms BIGINT COMMENT '录制时长（毫秒）',
    harden_duration_ms BIGINT COMMENT '加固耗时（毫秒）',
    error_message TEXT COMMENT '错误信息',

    -- 时间戳
    started_at TIMESTAMP NULL COMMENT '录制开始时间',
    stopped_at TIMESTAMP NULL COMMENT '录制停止时间',
    hardened_at TIMESTAMP NULL COMMENT '加固完成时间',
    expires_at TIMESTAMP NULL COMMENT '过期时间',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    INDEX idx_project_id (project_id),
    INDEX idx_status (status),
    INDEX idx_test_id (test_id),
    INDEX idx_created_at (created_at),
    CONSTRAINT fk_recording_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='录制记录表';

-- 创建 xmind_tasks 表：XMind 生成任务
CREATE TABLE IF NOT EXISTS xmind_tasks (
    id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
    project_id VARCHAR(36) NOT NULL COMMENT '项目 ID',
    source_type VARCHAR(50) NOT NULL COMMENT '来源类型: SNAPSHOT, RECORDING, BATCH, COMBINED',
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING, GENERATING, COMPLETED, FAILED',

    -- 输入源引用
    snapshot_ids JSON COMMENT '关联的快照 ID 列表',
    recording_ids JSON COMMENT '关联的录制 ID 列表',
    url_list JSON COMMENT '批量模式的 URL 列表',

    -- 配置
    config_json JSON COMMENT '生成配置 JSON',
    custom_requirements TEXT COMMENT '用户自定义需求文本',

    -- 输出
    result_json LONGTEXT COMMENT 'LLM 生成的用例树 JSON',
    file_path VARCHAR(500) COMMENT '生成的 .xmind 文件路径',
    file_size BIGINT DEFAULT 0 COMMENT '文件大小（字节）',

    -- 统计
    total_modules INT DEFAULT 0 COMMENT '总模块数',
    total_cases INT DEFAULT 0 COMMENT '总用例数',
    generation_duration_ms BIGINT COMMENT '生成耗时（毫秒）',

    -- 审计
    prompt_hash VARCHAR(100) COMMENT 'Prompt 哈希值',
    error_message TEXT COMMENT '错误信息',

    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',

    INDEX idx_xmind_project_id (project_id),
    INDEX idx_xmind_status (status),
    INDEX idx_xmind_created_at (created_at),
    CONSTRAINT fk_xmindtask_project FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='XMind 生成任务表';

-- 创建完成
