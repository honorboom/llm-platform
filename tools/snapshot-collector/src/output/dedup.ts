/**
 * 元素去重与合并
 *
 * 去重策略：
 * - 通用元素：以 cssPath 为主键
 * - 链接：以 hrefProp + innerText 复合键
 * - 表单字段：以 name + formIndex 复合键
 *
 * 当两轮滚动采集产生重复元素时，保留第一次出现的。
 */
import type { RawElement } from '../types';

export function dedupElements(elements: RawElement[]): RawElement[] {
  const seen = new Map<string, RawElement>();

  for (const el of elements) {
    const key = getDeduplicationKey(el);
    if (!seen.has(key)) {
      seen.set(key, el);
    }
    // 如果已有，保留第一个（不覆盖）
  }

  return Array.from(seen.values());
}

function getDeduplicationKey(el: RawElement): string {
  // 链接：hrefProp + text 复合键
  if (el.tag === 'a' && el.href) {
    const text = (el.innerText || '').trim().slice(0, 50);
    return `link:${el.href}|${text}|${el.frameContext}`;
  }

  // 表单字段：name + formIndex
  if (isFormField(el) && el.name) {
    return `field:${el.name}|form${el.formIndex ?? 'none'}|${el.frameContext}`;
  }

  // 有 data-testid 的元素用 testid 做主键
  if (el.dataTestId) {
    return `testid:${el.dataTestId}|${el.frameContext}`;
  }

  // 有稳定 id 的元素
  if (el.id && !isDynamicId(el.id)) {
    return `id:${el.id}|${el.frameContext}`;
  }

  // 默认：cssPath
  return `css:${el.cssPath}|${el.frameContext}`;
}

function isFormField(el: RawElement): boolean {
  return el.tag === 'input' || el.tag === 'textarea' || el.tag === 'select';
}

function isDynamicId(id: string): boolean {
  if (/^el-id-/.test(id)) return true;
  if (/^rc-/.test(id)) return true;
  if (/^:r[0-9]+:/.test(id)) return true;
  if (/[0-9]{5,}/.test(id)) return true;
  return false;
}
