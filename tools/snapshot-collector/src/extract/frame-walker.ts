/**
 * iframe 递归遍历器
 *
 * 递归遍历 page.mainFrame() 及所有子 frame，在每个 frame 中
 * 执行 element-extractor 的 browserExtractFn 提取元素。
 */
import type { Frame, Page } from 'playwright';
import type { ExtractionResult, ErrorEntry, RawElement, RawFormData } from '../types';
import { browserExtractFn } from './element-extractor';

export interface WalkResult {
  elements: RawElement[];
  forms: RawFormData[];
  iframeCount: number;
  shadowRootCount: number;
}

export async function walkFrames(
  page: Page,
  errors: ErrorEntry[]
): Promise<WalkResult> {
  const allElements: RawElement[] = [];
  const allForms: RawFormData[] = [];
  let iframeCount = 0;
  let totalShadowRootCount = 0;

  async function processFrame(frame: Frame, path: string): Promise<void> {
    try {
      // 等待 frame 加载完成
      await frame.waitForLoadState('domcontentloaded', { timeout: 10000 }).catch(() => {
        // frame 加载超时不阻塞
      });

      // 在 frame 中执行提取
      const result: ExtractionResult = await frame.evaluate(browserExtractFn, path);

      allElements.push(...result.elements);
      totalShadowRootCount += result.shadowRootCount;

      // 处理表单：给表单加上 frame context 前缀
      for (const form of result.forms) {
        allForms.push(form);
      }
    } catch (e) {
      errors.push({
        source: 'frame-walker',
        message: `Frame 提取失败 [${path}]: ${(e as Error).message}`,
        timestamp: new Date().toISOString(),
      });
    }

    // 递归子 frame
    const childFrames = frame.childFrames();
    for (const child of childFrames) {
      iframeCount++;
      const childName = child.name() || extractFrameIdentifier(child.url());
      const childPath = `${path} > frame[${childName}]`;

      try {
        await processFrame(child, childPath);
      } catch (e) {
        errors.push({
          source: 'frame-walker',
          message: `子 Frame 处理失败 [${childPath}]: ${(e as Error).message}`,
          timestamp: new Date().toISOString(),
        });
      }
    }
  }

  await processFrame(page.mainFrame(), 'main');

  return {
    elements: allElements,
    forms: allForms,
    iframeCount,
    shadowRootCount: totalShadowRootCount,
  };
}

/** 从 URL 中提取 frame 标识（路径部分） */
function extractFrameIdentifier(url: string): string {
  try {
    const parsed = new URL(url);
    return parsed.pathname.split('/').pop() || parsed.hostname;
  } catch {
    return url.slice(0, 50);
  }
}
