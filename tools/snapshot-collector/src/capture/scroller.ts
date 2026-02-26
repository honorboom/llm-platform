/**
 * 虚拟列表滚动采集
 *
 * 对页面执行分段滚动（模拟用户行为），触发虚拟列表渲染更多元素。
 * 采用两轮采集策略：
 *   第1轮：从顶部滚动到底部
 *   第2轮：从底部滚回顶部
 * 两轮之间由 frame-walker 分别提取元素，最后通过 dedup 去重。
 */
import type { Page } from 'playwright';
import type { ErrorEntry } from '../types';

const SCROLL_STEP_PX = 600;
const SCROLL_DELAY_MS = 300;
const MAX_SCROLL_ITERATIONS = 50;

export async function scrollForVirtualList(
  page: Page,
  errors: ErrorEntry[]
): Promise<{ rounds: number }> {
  let rounds = 0;

  try {
    // 第1轮：从顶部滚动到底部
    await scrollToBottom(page);
    rounds++;

    // 回到顶部
    await page.evaluate(() => window.scrollTo(0, 0));
    await page.waitForTimeout(SCROLL_DELAY_MS);

    // 第2轮：再次滚动到底部（触发虚拟列表渲染新元素）
    await scrollToBottom(page);
    rounds++;

    // 回到顶部（恢复页面状态）
    await page.evaluate(() => window.scrollTo(0, 0));
    await page.waitForTimeout(SCROLL_DELAY_MS);

  } catch (e) {
    errors.push({
      source: 'scroller',
      message: `虚拟列表滚动失败: ${(e as Error).message}`,
      timestamp: new Date().toISOString(),
    });
  }

  return { rounds };
}

async function scrollToBottom(page: Page): Promise<void> {
  let previousHeight = 0;
  let iterations = 0;

  while (iterations < MAX_SCROLL_ITERATIONS) {
    const currentHeight = await page.evaluate(() => document.documentElement.scrollHeight);

    if (currentHeight === previousHeight) {
      // 已到底部
      break;
    }

    previousHeight = currentHeight;

    // 分段滚动
    await page.evaluate((step) => {
      window.scrollBy(0, step);
    }, SCROLL_STEP_PX);

    await page.waitForTimeout(SCROLL_DELAY_MS);
    iterations++;
  }
}
