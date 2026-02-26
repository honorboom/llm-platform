-- 页面快照相关表 - 用于存储和管理页面分析结果

USE test_platform;

-- page_snapshots 表：保存页面快照信息
CREATE TABLE IF NOT EXISTS page_snapshots (
  id VARCHAR(36) PRIMARY KEY COMMENT 'UUID',
  project_id VARCHAR(36) NOT NULL COMMENT '项目 ID',
  session_id VARCHAR(36) COMMENT '关联的对话会话 ID',
  url VARCHAR(500) NOT NULL COMMENT '页面 URL',
  url_hash VARCHAR(64) UNIQUE COMMENT 'URL 的 SHA256 哈希值（用于快速查找）',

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

-- page_snapshot_refs 表：页面快照引用关系（用于跟踪测试脚本中对页面的引用）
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
