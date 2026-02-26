/**
 * 采集模块 - 截图 + HTML + Trace
 */
import * as fs from 'fs';
import * as path from 'path';
import type { BrowserContext, Page } from 'playwright';
import type { ErrorEntry } from '../types';

export interface CaptureResult {
  screenshotPath: string | null;
  htmlPath: string | null;
}

/**
 * 采集截图和 HTML
 */
export async function captureArtifacts(
  page: Page,
  outputDir: string,
  errors: ErrorEntry[]
): Promise<CaptureResult> {
  let screenshotPath: string | null = null;
  let htmlPath: string | null = null;

  // 截图
  try {
    const screenshotFile = path.join(outputDir, 'screenshot.png');
    await page.screenshot({ path: screenshotFile, fullPage: true });
    screenshotPath = screenshotFile;
  } catch (e) {
    errors.push({
      source: 'capturer',
      message: `截图失败: ${(e as Error).message}`,
      timestamp: new Date().toISOString(),
    });
  }

  // HTML
  try {
    const htmlFile = path.join(outputDir, 'page.html');
    const html = await page.content();
    fs.writeFileSync(htmlFile, html, 'utf-8');
    htmlPath = htmlFile;
  } catch (e) {
    errors.push({
      source: 'capturer',
      message: `HTML 采集失败: ${(e as Error).message}`,
      timestamp: new Date().toISOString(),
    });
  }

  return { screenshotPath, htmlPath };
}

/**
 * 开始 Trace 录制
 */
export async function startTrace(
  context: BrowserContext,
  errors: ErrorEntry[]
): Promise<boolean> {
  try {
    await context.tracing.start({
      screenshots: true,
      snapshots: true,
      sources: false,
    });
    return true;
  } catch (e) {
    errors.push({
      source: 'capturer',
      message: `Trace 启动失败: ${(e as Error).message}`,
      timestamp: new Date().toISOString(),
    });
    return false;
  }
}

/**
 * 停止 Trace 录制并保存
 */
export async function stopTrace(
  context: BrowserContext,
  outputDir: string,
  errors: ErrorEntry[]
): Promise<string | null> {
  try {
    const tracePath = path.join(outputDir, 'trace.zip');
    await context.tracing.stop({ path: tracePath });
    return tracePath;
  } catch (e) {
    errors.push({
      source: 'capturer',
      message: `Trace 保存失败: ${(e as Error).message}`,
      timestamp: new Date().toISOString(),
    });
    return null;
  }
}
