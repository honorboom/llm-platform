/**
 * 选择器生成器 - 按稳定性优先级生成候选选择器
 */
import type { RawElement, SelectorResult } from '../types';

/** 动态 ID 正则：这些 ID 每次页面加载都不同 */
const DYNAMIC_ID_PATTERNS = [
  /^el-id-/,          // Element Plus 动态 ID
  /^rc-/,             // Ant Design 动态 ID
  /^:r[0-9]+:/,       // React 18 useId
  /^headlessui-/,     // Headless UI
  /[0-9]{5,}/,        // 包含 5+ 位数字序列
  /^[0-9a-f]{8}-/,    // UUID 前缀
];

function isDynamicId(id: string): boolean {
  return DYNAMIC_ID_PATTERNS.some(pattern => pattern.test(id));
}

function escapeSelector(text: string): string {
  return text.replace(/["\\]/g, '\\$&');
}

export function generateSelectors(el: RawElement): SelectorResult {
  const candidates: Array<{ selector: string; score: number }> = [];

  // 优先级 1: data-testid（0.99）
  if (el.dataTestId) {
    candidates.push({
      selector: `data-testid=${el.dataTestId}`,
      score: 0.99,
    });
  }

  // 优先级 2: role + name（0.90）
  if (el.role && el.ariaLabel) {
    candidates.push({
      selector: `role=${el.role}[name=${el.ariaLabel}]`,
      score: 0.90,
    });
  } else if (el.tag === 'button' && el.innerText && el.innerText.length < 30) {
    candidates.push({
      selector: `role=button[name=${el.innerText.trim()}]`,
      score: 0.90,
    });
  } else if (el.tag === 'a' && el.innerText && el.innerText.length < 30) {
    candidates.push({
      selector: `role=link[name=${el.innerText.trim()}]`,
      score: 0.90,
    });
  }

  // 优先级 3: id（排除动态 ID）（0.85）
  if (el.id && !isDynamicId(el.id)) {
    candidates.push({
      selector: `id=${el.id}`,
      score: 0.85,
    });
  }

  // 优先级 4: name 属性（表单字段）（0.80）
  if (el.name && isFormField(el.tag, el.type)) {
    candidates.push({
      selector: `name=${el.name}`,
      score: 0.80,
    });
  }

  // 优先级 5: placeholder（0.70）
  if (el.placeholder && el.placeholder.length < 50) {
    candidates.push({
      selector: `placeholder=${el.placeholder}`,
      score: 0.70,
    });
  }

  // 优先级 6: text_exact（短文本 < 30 字符）（0.60）
  if (el.innerText && el.innerText.trim().length > 0 && el.innerText.trim().length < 30) {
    const text = el.innerText.trim();
    if (isClickable(el.tag, el.role)) {
      candidates.push({
        selector: `text_exact=${text}`,
        score: 0.60,
      });
    }
  }

  // 优先级 7: CSS 选择器（最后手段）（0.40）
  const cssSelector = buildCssSelector(el);
  if (cssSelector) {
    candidates.push({
      selector: `css=${cssSelector}`,
      score: 0.40,
    });
  }

  // 排序取最优
  candidates.sort((a, b) => b.score - a.score);

  if (candidates.length === 0) {
    // 兜底：用标签名
    return {
      primary: `css=${el.tag}`,
      candidates: [`css=${el.tag}`],
      score: 0.10,
    };
  }

  return {
    primary: candidates[0].selector,
    candidates: candidates.map(c => c.selector),
    score: candidates[0].score,
  };
}

function isFormField(tag: string, type: string | null): boolean {
  if (tag === 'input' || tag === 'textarea' || tag === 'select') return true;
  return false;
}

function isClickable(tag: string, role: string | null): boolean {
  if (tag === 'button' || tag === 'a') return true;
  if (role === 'button' || role === 'link' || role === 'tab' || role === 'menuitem') return true;
  return false;
}

function buildCssSelector(el: RawElement): string | null {
  let selector = el.tag;

  // 添加稳定的 class（排除动态 class）
  if (el.className && typeof el.className === 'string') {
    const stableClasses = el.className
      .split(/\s+/)
      .filter(cls => cls.length > 0)
      .filter(cls => !isDynamicClass(cls))
      .slice(0, 2); // 最多取 2 个 class

    if (stableClasses.length > 0) {
      selector += '.' + stableClasses.join('.');
    }
  }

  // 添加 type 属性（input 元素）
  if (el.tag === 'input' && el.type) {
    selector += `[type="${escapeSelector(el.type)}"]`;
  }

  return selector !== el.tag ? selector : null;
}

function isDynamicClass(cls: string): boolean {
  // 排除包含哈希、数字序列的动态类名
  if (/[0-9a-f]{6,}/.test(cls)) return true;
  if (/^_/.test(cls)) return true; // CSS Modules 前缀
  if (/--[0-9]+$/.test(cls)) return true; // BEM 动态变体
  return false;
}
