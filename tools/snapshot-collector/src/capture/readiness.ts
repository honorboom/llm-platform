/**
 * 页面就绪等待策略
 */
import type { Page } from 'playwright';
import type { ReadyStrategy, ErrorEntry } from '../types';

export async function waitForPageReady(
  page: Page,
  url: string,
  strategy: ReadyStrategy,
  globalTimeout: number,
  errors: ErrorEntry[]
): Promise<void> {
  // 1. 导航到目标 URL
  await page.goto(url, {
    waitUntil: strategy.waitUntil,
    timeout: globalTimeout,
  });

  // 2. 等待 mustHaveSelectors 全部可见
  if (strategy.mustHaveSelectors && strategy.mustHaveSelectors.length > 0) {
    const selectorTimeout = strategy.selectorTimeout || 10000;

    for (const selector of strategy.mustHaveSelectors) {
      try {
        await page.waitForSelector(selector, {
          state: 'visible',
          timeout: selectorTimeout,
        });
      } catch (e) {
        const err: ErrorEntry = {
          source: 'readiness',
          message: `mustHaveSelector 超时: "${selector}" - ${(e as Error).message}`,
          timestamp: new Date().toISOString(),
        };
        errors.push(err);
        // 非致命错误，继续等待其他选择器
      }
    }
  }

  // 3. 额外等待
  if (strategy.extraWaitMs && strategy.extraWaitMs > 0) {
    await page.waitForTimeout(strategy.extraWaitMs);
  }
}
