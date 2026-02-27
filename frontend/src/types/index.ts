// ===================== 项目相关类型 =====================
export interface Project {
  id: string
  name: string
  baseUrl: string
  urls?: string[]
  allowedDomains: string[]
  environment?: 'test' | 'stage' | 'prod'
  budgets?: ProjectBudgets
  createdAt: string
  updatedAt: string
  createdBy?: string
}

export interface ProjectBudgets {
  max_steps: number
  max_time_sec: number
  max_api_calls: number
  max_concurrent: number
}

export interface AuthStrategy {
  id: string
  projectId: string
  name: string
  type: 'cookie' | 'token' | 'authorization_header'
  injection_timing: 'before_each_run' | 'once_at_start'
  key_ref?: string
  strategy_value?: string
}

export interface ProjectKey {
  id: string
  projectId: string
  name: string
  keyPrefix: string
  createdAt: string
}

// ===================== 测试用例相关类型 =====================
export interface TestCase {
  id: string
  projectId: string
  name: string
  description?: string
  tags: string[]
  version: number
  dslJson: string
  dsl?: TestDsl
  lastRunStatus?: RunResult
  lastRunTime?: string
  createdAt: string
  updatedAt: string
  createdBy?: string
}

export interface TestDsl {
  meta: {
    name: string
    version: string
    tags: string[]
    description?: string
    author?: string
  }
  data?: Record<string, any>
  schemas?: JsonSchema[]
  budgets?: ProjectBudgets
  steps: TestStep[]
}

export interface TestStep {
  step_id: string
  type: 'ui_navigate' | 'ui_click' | 'ui_input' | 'api_request' | 'assertion' | 'wait'
  action?: string
  target?: string
  selector?: string
  text?: string
  method?: string
  url?: string
  description?: string
  timeout?: number
  [key: string]: any
}

export interface JsonSchema {
  name: string
  type: string
  definition: Record<string, any>
}

// ===================== 测试运行相关类型 =====================
export enum RunStatus {
  QUEUED = 'QUEUED',
  RUNNING = 'RUNNING',
  DONE = 'DONE',
  ERROR = 'ERROR'
}

export enum RunResult {
  PASS = 'PASS',
  FAIL = 'FAIL',
  ERROR = 'ERROR'
}

export interface Run {
  id: string
  projectId: string
  testcaseId: string
  caseName?: string
  projectName?: string
  status: RunStatus
  result?: RunResult
  startedAt?: string
  endedAt?: string
  durationMs?: number
  triggeredBy?: 'manual' | 'chat' | 'ci' | 'api'
  llmPlanJson?: string
  summaryJson?: string
  budgetUsedJson?: string
  createdAt: string
  updatedAt?: string
  createdBy?: string
}

export interface RunSummary {
  pass_count: number
  fail_count: number
  total_steps: number
  assertions_passed: number
  total_assertions: number
  duration_ms: number
  first_failure_step_id?: string
  error_message?: string
  budgets_used: ProjectBudgets & {
    steps_used: number
    time_used_sec: number
    api_calls_used: number
  }
}

// ===================== 步骤结果相关类型 =====================
export enum StepStatus {
  PASS = 'PASS',
  FAIL = 'FAIL',
  SKIP = 'SKIP'
}

export interface StepResult {
  id: string
  runId: string
  stepId: string
  stepIndex: number
  type: string
  description?: string
  status: StepStatus
  error?: string
  errorType?: string
  assertionsPassed: number
  totalAssertions: number
  actualDurationMs: number
  timingMs?: number
  input?: Record<string, any>
  output?: Record<string, any>
  createdAt: string
}

export interface NetworkRequest {
  id: string
  runId: string
  method: string
  url: string
  statusCode: number
  requestHeaders?: Record<string, string>
  requestBody?: string
  responseHeaders?: Record<string, string>
  responseBody?: string
  responseTimeMs: number
  assertionType?: string
  assertionPassed?: boolean
  assertionMessage?: string
  createdAt: string
}

// ===================== 工件相关类型 =====================
export enum ArtifactType {
  TRACE = 'TRACE',
  SCREENSHOT = 'SCREENSHOT',
  NETWORK = 'NETWORK',
  API_DUMP = 'API_DUMP',
  LOG = 'LOG'
}

export interface Artifact {
  id: string
  runId: string
  type: ArtifactType
  fileName: string
  filePath: string
  fileSize: number
  metaJson?: string
  stepId?: string
  createdAt: string
}

// ===================== Dashboard 统计类型 =====================
export interface RunStats {
  total: number
  queued: number
  running: number
  done: number
  error: number
}

export interface ResultStats {
  pass_count: number
  fail_count: number
  pass_rate: number
}

export interface FlakyTestCase {
  case_id: string
  case_name: string
  failure_rate: number
  failure_count: number
  last_failure_time: string
}

export interface FailedRunTop {
  project_id: string
  project_name: string
  case_id: string
  case_name: string
  failure_count: number
  last_failure_time: string
}

export interface QueueStats {
  length: number
  throughput: number
  status: 'running' | 'paused'
}

export interface WorkerStats {
  online_count: number
  offline_count: number
  total_count: number
}

export interface Worker {
  id: string
  name: string
  concurrency: number
  last_heartbeat: string
  status: 'online' | 'offline'
  current_run_id?: string
  run_count: number
}

// ===================== 聊天相关类型 =====================
export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  timestamp: number
  run_id?: string
  dslJson?: string
  testcaseId?: string
}

export interface ChatSession {
  id: string
  name: string
  messages: ChatMessage[]
  createdAt: number
  updatedAt: number
}

// ===================== LLM 设置相关类型 =====================
export interface LLMSettings {
  provider: 'openai' | 'azure' | 'custom'
  base_url?: string
  model: string
  temperature: number
  top_p: number
  max_tokens: number
  force_json_output: boolean
  created_at?: string
  updated_at?: string
}

export interface LLMStats {
  call_count: number
  monthly_cost?: number
  avg_response_time_ms: number
  success_rate: number
}

// ===================== 页面快照相关类型 =====================
export interface PageSnapshot {
  id: string
  projectId: string
  sessionId?: string
  url: string
  title: string
  description?: string
  urlHash: string
  pageStructure?: string
  interactiveElements?: string
  forms?: string
  navigationLinks?: string
  metaInfo?: string
  analysisStatus: 'pending' | 'completed' | 'failed'
  analysisError?: string
  version: number
  isLatest: boolean
  totalElements?: number
  formCount?: number
  linkCount?: number
  usedInScripts: number
  lastUsedAt?: string
  createdAt: string
  updatedAt: string
}

export interface InteractiveElement {
  id: string
  type: string
  selector: string
  label?: string
  placeholder?: string
  visible: boolean
  required?: boolean
  value?: string
}

export interface FormInfo {
  id: string
  name?: string
  selector: string
  fieldIds: string[]
  submitButton?: string
  method?: string
  action?: string
}

export interface NavigationLink {
  id: string
  text: string
  href: string
  selector: string
}

export interface PageMetaInfo {
  language?: string
  viewport?: string
  scripts?: number
  styles?: number
  hasJavaScript: boolean
  isResponsive: boolean
}

export interface SnapshotSummary {
  snapshot: PageSnapshot
  elements: InteractiveElement[]
  forms: FormInfo[]
  links: NavigationLink[]
  meta: PageMetaInfo
}

export interface SnapshotStats {
  totalSnapshots: number
  snapshotsByProject: Record<string, number>
  mostUsedUrls: Array<{ url: string; snapshotCount: number; lastUsed: string }>
  analysisSuccessRate: number
}

// ===================== 录制相关类型 =====================
export enum RecordingStatus {
  RECORDING = 'RECORDING',
  STOPPED = 'STOPPED',
  HARDENING = 'HARDENING',
  HARDENED = 'HARDENED',
  FAILED = 'FAILED',
}

export interface Recording {
  id: string
  projectId: string
  name: string
  goal?: string
  status: RecordingStatus
  targetUrl: string
  traceRef?: string
  harRef?: string
  manifestRef?: string
  assetDir?: string
  snapshotIds?: string[]
  planIrRef?: string
  testId?: string
  planIrHash?: string
  compilerVersion?: string
  promptVersion?: string
  stepCount: number
  durationMs: number
  hardenDurationMs?: number
  errorMessage?: string
  startedAt?: string
  stoppedAt?: string
  hardenedAt?: string
  expiresAt?: string
  createdAt: string
  updatedAt?: string
}

export interface RecordingUserStep {
  index: number
  action: string
  elementId?: string
  snapshotId?: string
  url?: string
  valueMasked?: string
  label?: string
  timestampMs: number
  screenshotRef?: string
}

export interface RecordingManifest {
  recording_id: string
  project_id: string
  name: string
  goal?: string
  target_url: string
  status: string
  trace_ref: string
  har_ref?: string
  snapshots: Array<{
    snapshot_id: string
    url: string
    title?: string
    element_count?: number
  }>
  screenshots: Array<{
    name: string
    path: string
    timestamp_ms: number
    url?: string
  }>
  network_summary?: {
    total_requests: number
    api_calls: Array<{
      method: string
      url_pattern: string
      status: number
      response_time_ms?: number
    }>
    static_resources: number
    failed_requests: number
  }
  user_steps: RecordingUserStep[]
  timing: {
    started_at: string
    stopped_at: string
    duration_ms: number
  }
}

export interface HardenResult {
  recordingId: string
  status: string
  planIrRef?: string
  planIrHash?: string
  testId?: string
  testName?: string
  dslHash?: string
  compilerVersion?: string
  promptVersion?: string
  stepsCount?: number
  assertionsCount?: number
  hardenedAt?: string
  hardenDurationMs?: number
  repairApplied?: boolean
  fragileSteps?: string[]
}

// ===================== XMind 相关类型 =====================
export interface XMindTask {
  taskId: string
  projectId: string
  sourceType: 'SNAPSHOT' | 'RECORDING' | 'BATCH' | 'COMBINED' | 'REQUIREMENT'
  status: 'PENDING' | 'GENERATING' | 'COMPLETED' | 'FAILED'
  totalModules?: number
  totalCases?: number
  generationDurationMs?: number
  fileSize?: number
  errorMessage?: string
  createdAt: string
  updatedAt?: string
}

export interface XMindTopicNode {
  title: string
  notes?: string
  labels?: string[]
  markers?: string[]
  children?: XMindTopicNode[]
}

export interface XMindSheet {
  sheet_name: string
  root_topic: XMindTopicNode
}

export interface XMindTree {
  tree_version: string
  project_name: string
  summary?: {
    total_modules: number
    total_cases: number
    coverage_analysis?: string
  }
  sheets: XMindSheet[]
}

export interface XMindConfig {
  depth?: number
  scenarioTypes?: string[]
  customRequirements?: string
}
