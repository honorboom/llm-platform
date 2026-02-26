/**
 * 输出写入 - 生成 snapshot.json
 *
 * 输出格式兼容后端 PageSnapshotService.importFromExternalJson()
 */
import * as fs from 'fs';
import * as path from 'path';
import { v4 as uuidv4 } from 'uuid';
import type {
  RawElement,
  RawFormData,
  UIElement,
  LinkInfo,
  FormInfo,
  FormField,
  ErrorEntry,
  ViewportSize,
  PageMeta,
  SnapshotStats,
  BoundingBox,
} from '../types';
import { generateSelectors } from '../extract/selector-generator';

interface WriteInput {
  url: string;
  title: string;
  elements: RawElement[];
  forms: RawFormData[];
  meta: PageMeta;
  screenshotPath: string | null;
  htmlPath: string | null;
  tracePath: string | null;
  errors: ErrorEntry[];
  iframeCount: number;
  shadowRootCount: number;
  viewport: ViewportSize;
}

export function writeSnapshot(outputDir: string, input: WriteInput): string {
  const snapshotId = `snap-${uuidv4()}`;
  const capturedAt = new Date().toISOString();

  // 转换元素
  const uiElements: UIElement[] = [];
  const links: LinkInfo[] = [];
  let elementIndex = 0;

  for (const raw of input.elements) {
    elementIndex++;
    const uid = `el_${String(elementIndex).padStart(4, '0')}`;
    const sel = generateSelectors(raw);
    const label = raw.ariaLabel || raw.innerText?.trim()?.slice(0, 80) || raw.placeholder || raw.name || raw.tag;

    const uiEl: UIElement = {
      uid,
      tag: raw.tag,
      type: raw.type,
      role: raw.role,
      label: label || raw.tag,
      selector: sel.primary,
      candidateSelectors: sel.candidates,
      visible: raw.visible,
      enabled: !raw.disabled,
      required: raw.required,
      value: raw.value,
      placeholder: raw.placeholder,
      boundingBox: raw.rect as BoundingBox | null,
      frameContext: raw.frameContext,
      inShadowDom: raw.inShadowDom,
      stabilityScore: sel.score,
    };
    uiElements.push(uiEl);

    // 链接
    if (raw.tag === 'a' && (raw.href || raw.hrefAttr)) {
      links.push({
        uid,
        text: (raw.innerText || '').trim().slice(0, 200),
        hrefAttr: raw.hrefAttr || '',
        hrefProp: raw.href || '',
        selector: sel.primary,
        isNavigation: raw.isInNavContainer,
        frameContext: raw.frameContext,
      });
    }
  }

  // 转换表单
  const formInfos: FormInfo[] = input.forms.map((rawForm, idx) => {
    const formUid = `form_${String(idx + 1).padStart(3, '0')}`;

    // 查找属于此表单的字段
    const fields: FormField[] = [];
    for (const raw of input.elements) {
      if (raw.formIndex === rawForm.index && isFormField(raw.tag)) {
        const sel = generateSelectors(raw);
        fields.push({
          uid: `${formUid}_field_${fields.length + 1}`,
          tag: raw.tag,
          type: raw.type || 'text',
          name: raw.name || '',
          label: raw.ariaLabel || raw.placeholder || raw.name || raw.tag,
          selector: sel.primary,
          value: raw.value || '',
          required: raw.required,
          placeholder: raw.placeholder || '',
        });
      }
    }

    return {
      uid: formUid,
      name: rawForm.name,
      selector: `css=${rawForm.selector}`,
      method: rawForm.method,
      action: rawForm.action,
      fields,
    };
  });

  // 统计
  const stats: SnapshotStats = {
    totalElements: uiElements.length,
    formCount: formInfos.length,
    linkCount: links.length,
    iframeCount: input.iframeCount,
    shadowRootCount: input.shadowRootCount,
  };

  // 构建兼容 importFromExternalJson 的输出格式
  const importCompatible = {
    url: input.url,
    title: input.title,
    snapshotId,
    description: '',
    version: 1,
    elements: {
      elements: uiElements.map(el => ({
        id: el.uid,
        type: el.tag,
        selector: el.selector,
        label: el.label,
        placeholder: el.placeholder || undefined,
        required: el.required,
        visible: el.visible,
        enabled: el.enabled,
        value: el.value || undefined,
        role: el.role || undefined,
        candidateSelectors: el.candidateSelectors,
        stabilityScore: el.stabilityScore,
        frameContext: el.frameContext !== 'main' ? el.frameContext : undefined,
        inShadowDom: el.inShadowDom || undefined,
        boundingBox: el.boundingBox || undefined,
      })),
    },
    forms: {
      forms: formInfos.map(f => ({
        id: f.uid,
        name: f.name,
        selector: f.selector,
        method: f.method,
        action: f.action,
        fieldIds: f.fields.map(field => field.uid),
        fields: f.fields,
      })),
    },
    links: {
      links: links.map(l => ({
        id: l.uid,
        text: l.text,
        href: l.hrefProp,
        hrefAttr: l.hrefAttr,
        selector: l.selector,
        isNavigation: l.isNavigation,
        frameContext: l.frameContext !== 'main' ? l.frameContext : undefined,
      })),
    },
    metaInfo: {
      language: input.meta.language,
      viewport: input.meta.viewport,
      hasJavaScript: input.meta.hasJavaScript,
      isResponsive: input.meta.isResponsive,
      userAgent: input.meta.userAgent,
    },
    pageStructure: {
      elementCount: stats.totalElements,
      interactiveElements: uiElements.filter(e => isInteractive(e.tag)).length,
    },
    _extended: {
      capturedAt,
      screenshotPath: input.screenshotPath ? path.relative(outputDir, input.screenshotPath) : null,
      htmlPath: input.htmlPath ? path.relative(outputDir, input.htmlPath) : null,
      tracePath: input.tracePath ? path.relative(outputDir, input.tracePath) : null,
      iframeCount: stats.iframeCount,
      shadowRootCount: stats.shadowRootCount,
      errors: input.errors,
      stats,
    },
  };

  const outputPath = path.join(outputDir, 'snapshot.json');
  fs.writeFileSync(outputPath, JSON.stringify(importCompatible, null, 2), 'utf-8');

  return outputPath;
}

function isFormField(tag: string): boolean {
  return tag === 'input' || tag === 'textarea' || tag === 'select';
}

function isInteractive(tag: string): boolean {
  return ['button', 'a', 'input', 'select', 'textarea'].includes(tag);
}
