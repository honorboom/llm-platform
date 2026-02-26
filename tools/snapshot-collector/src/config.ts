/**
 * 配置加载与默认值
 */
import * as fs from 'fs';
import * as path from 'path';
import type { SnapshotConfig } from './types';

const DEFAULT_CONFIG: SnapshotConfig = {
  url: '',
  auth: { mode: 'none' },
  readyStrategy: {
    waitUntil: 'networkidle',
    mustHaveSelectors: [],
    extraWaitMs: 0,
    selectorTimeout: 10000,
  },
  viewport: { width: 1920, height: 1080 },
  traceEnabled: false,
  outputDir: './output',
  scrollForVirtualList: false,
  timeout: 60000,
  headless: true,
};

export function loadConfig(configPath: string): SnapshotConfig {
  const absPath = path.resolve(configPath);
  if (!fs.existsSync(absPath)) {
    throw new Error(`配置文件不存在: ${absPath}`);
  }

  const raw = fs.readFileSync(absPath, 'utf-8');
  let userConfig: Partial<SnapshotConfig>;
  try {
    userConfig = JSON.parse(raw);
  } catch (e) {
    throw new Error(`配置文件 JSON 解析失败: ${absPath}`);
  }

  if (!userConfig.url) {
    throw new Error('配置缺少必填字段: url');
  }

  // 深度合并
  const config: SnapshotConfig = {
    ...DEFAULT_CONFIG,
    ...userConfig,
    auth: { ...DEFAULT_CONFIG.auth, ...userConfig.auth },
    readyStrategy: { ...DEFAULT_CONFIG.readyStrategy, ...userConfig.readyStrategy },
    viewport: { ...DEFAULT_CONFIG.viewport, ...userConfig.viewport },
  };

  // 确保输出目录存在
  const outDir = path.resolve(config.outputDir);
  if (!fs.existsSync(outDir)) {
    fs.mkdirSync(outDir, { recursive: true });
  }
  config.outputDir = outDir;

  return config;
}
