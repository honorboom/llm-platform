/**
 * 核心元素提取器 - 在 page.evaluate() 中运行
 *
 * 所有 DOM 操作在浏览器上下文中执行，读取 DOM property（非 attribute）。
 * 包含 Shadow DOM 递归扫描。
 */
import type { ExtractionResult, RawElement, RawFormData } from '../types';

/**
 * 浏览器端提取函数 — 传入 page.evaluate()
 * 注意：此函数体会被序列化到浏览器，不能引用外部变量
 */
export function browserExtractFn(frameContext: string): ExtractionResult {
  let shadowRootCount = 0;

  /** 检查元素是否可见 */
  function isVisible(el: Element): boolean {
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') {
      return false;
    }
    const rect = el.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  }

  /** 生成 CSS path 用于去重 */
  function getCssPath(el: Element): string {
    const parts: string[] = [];
    let current: Element | null = el;
    while (current && current !== document.documentElement) {
      let part = current.tagName.toLowerCase();
      if (current.id && !/[0-9]{5,}/.test(current.id) && !/^el-id-/.test(current.id)) {
        part += '#' + current.id;
        parts.unshift(part);
        break;
      }
      // 在同级中的索引
      if (current.parentElement) {
        const siblings = Array.from(current.parentElement.children).filter(
          s => s.tagName === current!.tagName
        );
        if (siblings.length > 1) {
          const idx = siblings.indexOf(current) + 1;
          part += `:nth-of-type(${idx})`;
        }
      }
      parts.unshift(part);
      current = current.parentElement;
    }
    return parts.join(' > ');
  }

  /** 检查元素是否在导航容器中 */
  function isInNavContainer(el: Element): boolean {
    let current: Element | null = el;
    while (current) {
      const tag = current.tagName.toLowerCase();
      if (tag === 'nav' || tag === 'header' || tag === 'aside') return true;
      const cls = current.className?.toString() || '';
      if (/\b(nav|menu|sidebar|header)\b/i.test(cls)) return true;
      const role = current.getAttribute('role');
      if (role === 'navigation' || role === 'menu' || role === 'menubar') return true;
      current = current.parentElement;
    }
    return false;
  }

  /** 获取关联的 form index */
  function getFormIndex(el: Element, forms: HTMLFormElement[]): number | null {
    const htmlEl = el as HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement;
    if (htmlEl.form) {
      const idx = forms.indexOf(htmlEl.form);
      return idx >= 0 ? idx : null;
    }
    // 检查是否在 .el-form / .ant-form 等 CSS 框架表单中
    let current: Element | null = el;
    while (current) {
      if (current.tagName.toLowerCase() === 'form') {
        return forms.indexOf(current as HTMLFormElement);
      }
      if (current.matches?.('.el-form, .ant-form, [role="form"]')) {
        // 查找对应的 form 索引
        for (let i = 0; i < forms.length; i++) {
          if (forms[i] === current || forms[i].contains(current)) return i;
        }
      }
      current = current.parentElement;
    }
    return null;
  }

  /** 递归提取元素（含 Shadow DOM） */
  function extractFromRoot(root: Element | ShadowRoot | Document, ctx: string): RawElement[] {
    const results: RawElement[] = [];
    const selectors =
      'a, button, input, select, textarea, [role="button"], [role="link"], [role="tab"], [role="menuitem"], [role="checkbox"], [role="radio"], [role="switch"], [role="combobox"]';

    let elements: Element[];
    try {
      elements = Array.from(root.querySelectorAll(selectors));
    } catch {
      return results;
    }

    // 收集表单
    const allForms: HTMLFormElement[] = [];
    try {
      const formEls = root.querySelectorAll('form, .el-form, .ant-form, [role="form"]');
      formEls.forEach(f => allForms.push(f as HTMLFormElement));
    } catch { /* ignore */ }

    for (const el of elements) {
      try {
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        const htmlEl = el as any;
        const rect = el.getBoundingClientRect();

        results.push({
          tag: el.tagName.toLowerCase(),
          type: htmlEl.type || null,
          role: el.getAttribute('role'),
          ariaLabel: el.getAttribute('aria-label'),
          innerText: (el as HTMLElement).innerText?.slice(0, 200) || null,
          value: htmlEl.value !== undefined ? String(htmlEl.value) : null,
          href: htmlEl.href || null,
          hrefAttr: el.getAttribute('href'),
          placeholder: htmlEl.placeholder || null,
          name: el.getAttribute('name'),
          id: el.id || null,
          dataTestId: (el as HTMLElement).dataset?.testid || null,
          className: el.className?.toString() || '',
          disabled: !!(htmlEl.disabled),
          required: !!(htmlEl.required),
          visible: isVisible(el),
          rect: rect.width > 0 ? {
            x: Math.round(rect.x),
            y: Math.round(rect.y),
            width: Math.round(rect.width),
            height: Math.round(rect.height),
          } : null,
          frameContext: ctx,
          inShadowDom: root instanceof ShadowRoot,
          formIndex: getFormIndex(el, allForms),
          isInNavContainer: isInNavContainer(el),
          cssPath: getCssPath(el),
        });
      } catch {
        // 单个元素提取失败，跳过
      }
    }

    // Shadow DOM 递归
    try {
      const allElements = root.querySelectorAll('*');
      for (const el of Array.from(allElements)) {
        if (el.shadowRoot) {
          shadowRootCount++;
          const shadowResults = extractFromRoot(el.shadowRoot, ctx + ' >> shadow');
          results.push(...shadowResults);
        }
      }
    } catch { /* ignore */ }

    return results;
  }

  /** 提取表单数据 */
  function extractForms(root: Element | ShadowRoot | Document): RawFormData[] {
    const formResults: RawFormData[] = [];
    try {
      const formEls = root.querySelectorAll('form, .el-form, .ant-form, [role="form"]');
      formEls.forEach((formEl, index) => {
        const htmlForm = formEl as HTMLFormElement;
        const fieldSelectors = 'input, textarea, select, .el-input input, .el-select input, .el-textarea textarea';
        const fields = formEl.querySelectorAll(fieldSelectors);
        const fieldPaths: string[] = [];
        fields.forEach(field => {
          fieldPaths.push(getCssPath(field));
        });

        formResults.push({
          index,
          name: htmlForm.name || formEl.getAttribute('aria-label') || `form_${index}`,
          id: formEl.id || '',
          selector: getCssPath(formEl),
          method: htmlForm.method?.toUpperCase() || 'GET',
          action: htmlForm.action || '',
          fieldCssPaths: fieldPaths,
        });
      });
    } catch { /* ignore */ }
    return formResults;
  }

  const elements = extractFromRoot(document, frameContext);
  const forms = extractForms(document);

  return { elements, forms, shadowRootCount };
}
