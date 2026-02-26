-- 迁移脚本：为 projects 表添加 urls 列
-- 执行时间: 2026-02-12
-- 目的: 添加项目配置的 URL 列表，用于 LLM 对话时感知项目信息

USE test_platform;

-- 检查 urls 列是否已存在
ALTER TABLE projects
ADD COLUMN IF NOT EXISTS urls JSON COMMENT '项目配置的URL列表（用于自动分析页面快照）' AFTER allowed_domains;

-- 验证列是否添加成功
DESC projects;
