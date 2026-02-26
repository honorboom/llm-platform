/**
 * 页面快照采集器 - 类型定义
 */
import type { Cookie } from 'playwright';

// ============================================================
// 输入配置
// ============================================================

export interface SnapshotConfig {
  /** 目标页面 URL */
  url: string;
  /** 认证配置 */
  auth: AuthConfig;
  /** 页面就绪策略 */
  readyStrategy: ReadyStrategy;
  /** 浏览器视口 */
  viewport: ViewportSize;
  /** 是否启用 Playwright Trace */
  traceEnabled: boolean;
  /** 输出目录 */
  outputDir: string;
  /** 是否为虚拟列表滚动采集 */
  scrollForVirtualList: boolean;
  /** 全局超时 ms */
  timeout: number;
  /** 浏览器是否 headless */
  headless: boolean;
}

export interface ViewportSize {
  width: number;
  height: number;
}

export interface AuthConfig {
  /** 认证模式 */
  mode: 'storageState' | 'persistent' | 'cookie' | 'manualLogin' | 'none';
  /** storageState 模式：保存的状态文件路径 */
  storageStatePath?: string;
  /** persistent 模式：Chrome 用户数据目录 */
  userDataDir?: string;
  /** cookie 模式：要注入的 cookie 数组 */
  cookies?: Cookie[];
  /** manualLogin 模式：登录操作步骤 */
  loginSteps?: LoginStep[];
  /** manualLogin 模式：登录前导航到的 URL（默认用 config.url） */
  loginUrl?: string;
}

export interface LoginStep {
  /** 操作类型 */
  action: 'fill' | 'click' | 'wait' | 'press' | 'goto';
  /** 元素选择器（fill/click/wait/press 需要） */
  selector?: string;
  /** 填充值（fill 需要） / URL（goto 需要） / 按键（press 需要） */
  value?: string;
  /** 等待条件（wait 的类型） */
  waitFor?: 'navigation' | 'selector' | 'timeout';
  /** 超时 ms */
  timeout?: number;
}

export interface ReadyStrategy {
  /** 页面加载等待条件 */
  waitUntil: 'load' | 'domcontentloaded' | 'networkidle';
  /** 所有这些选择器必须可见才算页面就绪 */
  mustHaveSelectors?: string[];
  /** 额外等待毫秒 */
  extraWaitMs?: number;
  /** 单个 selector 等待超时 ms */
  selectorTimeout?: number;
}

// ============================================================
// 提取的原始数据（page.evaluate 返回）
// ============================================================

export interface RawElement {
  tag: string;
  type: string | null;
  role: string | null;
  ariaLabel: string | null;
  innerText: string | null;
  value: string | null;
  href: string | null;
  hrefAttr: string | null;
  placeholder: string | null;
  name: string | null;
  id: string | null;
  dataTestId: string | null;
  className: string;
  disabled: boolean;
  required: boolean;
  visible: boolean;
  rect: { x: number; y: number; width: number; height: number } | null;
  frameContext: string;
  inShadowDom: boolean;
  /** 表单相关 */
  formIndex: number | null;
  /** 在容器中是否为导航链接 */
  isInNavContainer: boolean;
  /** CSS path 用于去重 */
  cssPath: string;
}

export interface RawFormData {
  index: number;
  name: string;
  id: string;
  selector: string;
  method: string;
  action: string;
  fieldCssPaths: string[];
}

export interface ExtractionResult {
  elements: RawElement[];
  forms: RawFormData[];
  shadowRootCount: number;
}

// ============================================================
// 输出数据
// ============================================================

export interface UIElement {
  uid: string;
  tag: string;
  type: string | null;
  role: string | null;
  label: string;
  selector: string;
  candidateSelectors: string[];
  visible: boolean;
  enabled: boolean;
  required: boolean;
  value: string | null;
  placeholder: string | null;
  boundingBox: BoundingBox | null;
  frameContext: string;
  inShadowDom: boolean;
  stabilityScore: number;
}

export interface BoundingBox {
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface LinkInfo {
  uid: string;
  text: string;
  hrefAttr: string;
  hrefProp: string;
  selector: string;
  isNavigation: boolean;
  frameContext: string;
}

export interface FormInfo {
  uid: string;
  name: string;
  selector: string;
  method: string;
  action: string;
  fields: FormField[];
}

export interface FormField {
  uid: string;
  tag: string;
  type: string;
  name: string;
  label: string;
  selector: string;
  value: string;
  required: boolean;
  placeholder: string;
}

export interface PageMeta {
  language: string;
  viewport: ViewportSize;
  hasJavaScript: boolean;
  isResponsive: boolean;
  userAgent: string;
}

export interface ErrorEntry {
  source: string;
  message: string;
  timestamp: string;
}

export interface SnapshotStats {
  totalElements: number;
  formCount: number;
  linkCount: number;
  iframeCount: number;
  shadowRootCount: number;
}

export interface SnapshotOutput {
  snapshotId: string;
  url: string;
  title: string;
  capturedAt: string;
  viewport: ViewportSize;
  screenshotPath: string;
  htmlPath: string | null;
  tracePath: string | null;
  elements: UIElement[];
  forms: FormInfo[];
  links: LinkInfo[];
  meta: PageMeta;
  errors: ErrorEntry[];
  stats: SnapshotStats;
}

// ============================================================
// 选择器生成结果
// ============================================================

export interface SelectorResult {
  primary: string;
  candidates: string[];
  score: number;
}

// ============================================================
// CLI 输出
// ============================================================

export interface CLIResult {
  success: boolean;
  snapshotPath?: string;
  error?: string;
}
