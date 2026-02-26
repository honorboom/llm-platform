/**
 * 认证模块 - 支持 4 种认证模式 + none
 */
import { chromium, type Browser, type BrowserContext, type Page } from 'playwright';
import type { AuthConfig, SnapshotConfig, LoginStep } from '../types';

export interface AuthResult {
  browser: Browser;
  context: BrowserContext;
  page: Page;
  /** persistent 模式下 browser 为 null */
  isPersistent: boolean;
}

export async function authenticate(config: SnapshotConfig): Promise<AuthResult> {
  const { auth, viewport, headless, timeout } = config;

  switch (auth.mode) {
    case 'storageState':
      return authenticateWithStorageState(auth, viewport, headless, timeout);
    case 'persistent':
      return authenticateWithPersistentContext(auth, viewport, headless, timeout);
    case 'cookie':
      return authenticateWithCookies(auth, config);
    case 'manualLogin':
      return authenticateWithManualLogin(auth, config);
    case 'none':
    default:
      return authenticateNone(viewport, headless, timeout);
  }
}

async function authenticateNone(
  viewport: { width: number; height: number },
  headless: boolean,
  timeout: number
): Promise<AuthResult> {
  const browser = await chromium.launch({ headless, timeout });
  const context = await browser.newContext({ viewport });
  const page = await context.newPage();
  return { browser, context, page, isPersistent: false };
}

async function authenticateWithStorageState(
  auth: AuthConfig,
  viewport: { width: number; height: number },
  headless: boolean,
  timeout: number
): Promise<AuthResult> {
  if (!auth.storageStatePath) {
    throw new Error('storageState 模式需要 storageStatePath');
  }
  const browser = await chromium.launch({ headless, timeout });
  const context = await browser.newContext({
    viewport,
    storageState: auth.storageStatePath,
  });
  const page = await context.newPage();
  return { browser, context, page, isPersistent: false };
}

async function authenticateWithPersistentContext(
  auth: AuthConfig,
  viewport: { width: number; height: number },
  headless: boolean,
  timeout: number
): Promise<AuthResult> {
  if (!auth.userDataDir) {
    throw new Error('persistent 模式需要 userDataDir');
  }
  const context = await chromium.launchPersistentContext(auth.userDataDir, {
    headless,
    viewport,
    timeout,
  });
  const page = context.pages()[0] || await context.newPage();
  // persistent 模式没有独立 browser 对象
  return { browser: null as unknown as Browser, context, page, isPersistent: true };
}

async function authenticateWithCookies(
  auth: AuthConfig,
  config: SnapshotConfig
): Promise<AuthResult> {
  if (!auth.cookies || auth.cookies.length === 0) {
    throw new Error('cookie 模式需要 cookies 数组');
  }
  const browser = await chromium.launch({ headless: config.headless, timeout: config.timeout });
  const context = await browser.newContext({ viewport: config.viewport });
  await context.addCookies(auth.cookies);
  const page = await context.newPage();
  return { browser, context, page, isPersistent: false };
}

async function authenticateWithManualLogin(
  auth: AuthConfig,
  config: SnapshotConfig
): Promise<AuthResult> {
  if (!auth.loginSteps || auth.loginSteps.length === 0) {
    throw new Error('manualLogin 模式需要 loginSteps 数组');
  }
  const browser = await chromium.launch({ headless: config.headless, timeout: config.timeout });
  const context = await browser.newContext({ viewport: config.viewport });
  const page = await context.newPage();

  // 先导航到登录页
  const loginUrl = auth.loginUrl || config.url;
  await page.goto(loginUrl, { waitUntil: 'domcontentloaded', timeout: config.timeout });

  // 执行登录步骤
  for (const step of auth.loginSteps) {
    await executeLoginStep(page, step, config.timeout);
  }

  return { browser, context, page, isPersistent: false };
}

async function executeLoginStep(page: Page, step: LoginStep, globalTimeout: number): Promise<void> {
  const timeout = step.timeout || globalTimeout;

  switch (step.action) {
    case 'goto':
      if (!step.value) throw new Error('goto 步骤需要 value (URL)');
      await page.goto(step.value, { waitUntil: 'domcontentloaded', timeout });
      break;

    case 'fill':
      if (!step.selector || step.value === undefined) {
        throw new Error('fill 步骤需要 selector 和 value');
      }
      await page.waitForSelector(step.selector, { state: 'visible', timeout });
      await page.fill(step.selector, step.value);
      break;

    case 'click':
      if (!step.selector) throw new Error('click 步骤需要 selector');
      await page.waitForSelector(step.selector, { state: 'visible', timeout });
      await page.click(step.selector);
      break;

    case 'press':
      if (!step.value) throw new Error('press 步骤需要 value (按键名)');
      if (step.selector) {
        await page.press(step.selector, step.value);
      } else {
        await page.keyboard.press(step.value);
      }
      break;

    case 'wait':
      if (step.waitFor === 'navigation') {
        await page.waitForNavigation({ timeout });
      } else if (step.waitFor === 'selector' && step.selector) {
        await page.waitForSelector(step.selector, { state: 'visible', timeout });
      } else {
        await page.waitForTimeout(step.timeout || 2000);
      }
      break;

    default:
      throw new Error(`未知的登录步骤类型: ${step.action}`);
  }
}

export async function cleanup(result: AuthResult): Promise<void> {
  try {
    if (result.isPersistent) {
      await result.context.close();
    } else {
      await result.browser?.close();
    }
  } catch {
    // 清理失败不影响主流程
  }
}
