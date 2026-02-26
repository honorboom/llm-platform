/**
 * Shadow DOM 递归扫描
 *
 * Shadow DOM 扫描已集成在 element-extractor.ts 的 browserExtractFn 中，
 * 因为 Shadow DOM 遍历必须在 page.evaluate() 的浏览器上下文中执行。
 *
 * 此模块提供辅助函数，用于在 Node.js 端处理 Shadow DOM 相关的后处理逻辑。
 */
import type { RawElement } from '../types';

/**
 * 标记 Shadow DOM 元素的 frame context 路径
 */
export function annotateShadowElements(elements: RawElement[]): RawElement[] {
  return elements.map(el => {
    if (el.inShadowDom && !el.frameContext.includes('shadow')) {
      return { ...el, frameContext: el.frameContext + ' >> shadow' };
    }
    return el;
  });
}

/**
 * 统计 Shadow DOM 中的元素数量
 */
export function countShadowElements(elements: RawElement[]): number {
  return elements.filter(el => el.inShadowDom).length;
}
