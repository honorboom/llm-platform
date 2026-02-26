/**
 * 页面快照采集器 - CLI 入口
 *
 * 用法: node dist/index.js <config.json>
 * 输出: stdout JSON { success: boolean, snapshotPath?: string, error?: string }
 */
import type { ErrorEntry, PageMeta, CLIResult } from './types';
import { loadConfig } from './config';
import { authenticate, cleanup } from './auth/authenticator';
import { waitForPageReady } from './capture/readiness';
import { scrollForVirtualList } from './capture/scroller';
import { captureArtifacts, startTrace, stopTrace } from './capture/capturer';
import { walkFrames } from './extract/frame-walker';
import { dedupElements } from './output/dedup';
import { writeSnapshot } from './output/writer';

async function main(): Promise<void> {
  const configPath = process.argv[2];
  if (!configPath) {
    const result: CLIResult = {
      success: false,
      error: '缺少配置文件路径参数。用法: node dist/index.js <config.json>',
    };
    process.stdout.write(JSON.stringify(result));
    process.exit(1);
  }

  const errors: ErrorEntry[] = [];
  let traceStarted = false;

  // 加载配置
  const config = loadConfig(configPath);

  // 认证 + 启动浏览器
  const authResult = await authenticate(config);
  const { context, page } = authResult;

  try {
    // Trace 开始（可选）
    if (config.traceEnabled) {
      traceStarted = await startTrace(context, errors);
    }

    // 导航 + 就绪等待
    await waitForPageReady(page, config.url, config.readyStrategy, config.timeout, errors);

    // 虚拟列表滚动（可选）
    if (config.scrollForVirtualList) {
      await scrollForVirtualList(page, errors);
    }

    // 元素提取（iframe 递归 + Shadow DOM）
    const walkResult = await walkFrames(page, errors);

    // 去重
    const dedupedElements = dedupElements(walkResult.elements);

    // 采集截图 + HTML
    const artifacts = await captureArtifacts(page, config.outputDir, errors);

    // Trace 停止（可选）
    let tracePath: string | null = null;
    if (traceStarted) {
      tracePath = await stopTrace(context, config.outputDir, errors);
    }

    // 收集页面元数据
    const meta: PageMeta = await page.evaluate(() => ({
      language: document.documentElement.lang || 'unknown',
      viewport: { width: window.innerWidth, height: window.innerHeight },
      hasJavaScript: true,
      isResponsive: !!document.querySelector('meta[name="viewport"]'),
      userAgent: navigator.userAgent,
    }));

    // 写入 snapshot.json
    const snapshotPath = writeSnapshot(config.outputDir, {
      url: page.url(),
      title: await page.title(),
      elements: dedupedElements,
      forms: walkResult.forms,
      meta,
      screenshotPath: artifacts.screenshotPath,
      htmlPath: artifacts.htmlPath,
      tracePath,
      errors,
      iframeCount: walkResult.iframeCount,
      shadowRootCount: walkResult.shadowRootCount,
      viewport: config.viewport,
    });

    // 输出结果到 stdout
    const result: CLIResult = {
      success: true,
      snapshotPath,
    };
    process.stdout.write(JSON.stringify(result));

  } catch (e) {
    const result: CLIResult = {
      success: false,
      error: (e as Error).message,
    };
    process.stdout.write(JSON.stringify(result));
    process.exit(1);

  } finally {
    await cleanup(authResult);
  }
}

// 执行
main().catch(err => {
  const result: CLIResult = {
    success: false,
    error: err.message || String(err),
  };
  process.stdout.write(JSON.stringify(result));
  process.exit(1);
});
