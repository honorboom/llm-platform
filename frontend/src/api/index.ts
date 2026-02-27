import axios, { AxiosResponse } from 'axios'
import {
  Run,
  RunStatus,
  StepResult,
  Artifact,
  Project,
  TestCase,
  RunStats,
  ResultStats,
  FlakyTestCase,
  FailedRunTop,
  QueueStats,
  WorkerStats,
  Worker,
  AuthStrategy,
  ProjectKey,
  LLMSettings,
  NetworkRequest,
  RunSummary,
  PageSnapshot,
  SnapshotSummary,
  SnapshotStats,
} from '../types/index.ts'

const api = axios.create({
  baseURL: '/api',
  timeout: 300000, // 增加到 5 分钟（300 秒）用于支持 LLM 调用
})

// ===================== Dashboard API =====================
export const dashboardApi = {
  // 获取运行统计
  getRunStats: (range?: 'today' | 'week' | 'month') => {
    const params = range ? { range } : {}
    return api.get<RunStats>('/runs/stats', { params })
  },
  // 获取结果统计
  getResultStats: () => api.get<ResultStats>('/runs/result-stats'),
  // 获取 Flaky 用例列表
  getFlakyList: (days?: number, limit?: number) => {
    const params = { days: days || 7, limit: limit || 10 }
    return api.get<FlakyTestCase[]>('/runs/flaky-list', { params })
  },
  // 获取失败 Top5
  getFailedTop: (limit?: number) => {
    const params = { limit: limit || 5 }
    return api.get<FailedRunTop[]>('/runs/failed-top', { params })
  },
}

// ===================== 项目 API =====================
export const projectApi = {
  getAll: (params?: any) => api.get<Project[]>('/projects', { params }),
  getById: (id: string) => api.get<Project>(`/projects/${id}`),
  create: (data: Partial<Project>) => api.post<Project>('/projects', data),
  update: (id: string, data: Partial<Project>) => api.put<Project>(`/projects/${id}`, data),
  delete: (id: string) => api.delete(`/projects/${id}`),
  testConnectivity: (id: string) => api.post(`/projects/${id}/test-connectivity`, {}),

  // 获取项目配置的所有 URL
  getProjectUrls: (projectId: string) => api.get(`/projects/${projectId}/urls`),

  // 分析页面快照
  analyzePageSnapshot: (url: string, projectId: string, forceRefresh?: boolean) => api.post('/pages/analyze', { url, projectId, forceRefresh: forceRefresh ? 'true' : 'false' }),

  // 项目密钥
  getKeys: (projectId: string) => api.get<ProjectKey[]>(`/projects/${projectId}/keys`),
  createKey: (projectId: string, data: any) => api.post<ProjectKey>(`/projects/${projectId}/keys`, data),
  deleteKey: (projectId: string, keyId: string) => api.delete(`/projects/${projectId}/keys/${keyId}`),

  // 认证策略
  getAuthStrategies: (projectId: string) => api.get<AuthStrategy[]>(`/projects/${projectId}/auth-strategies`),
  createAuthStrategy: (projectId: string, data: any) => api.post<AuthStrategy>(`/projects/${projectId}/auth-strategies`, data),
  updateAuthStrategy: (projectId: string, strategyId: string, data: any) => api.put<AuthStrategy>(`/projects/${projectId}/auth-strategies/${strategyId}`, data),
  deleteAuthStrategy: (projectId: string, strategyId: string) => api.delete(`/projects/${projectId}/auth-strategies/${strategyId}`),
}

// ===================== 页面分析 API =====================
export const pageApi = {
  // 获取项目的所有页面快照列表
  list: (projectId: string) => api.get(`/pages`, { params: { projectId } }),

  // 获取快照详情（含完整 JSON 数据）
  getDetail: (snapshotId: string) => api.get(`/pages/${snapshotId}`),

  // 删除快照
  delete: (snapshotId: string) => api.delete(`/pages/${snapshotId}`),
}

// ===================== 测试用例 API =====================
export const testCaseApi = {
  getAll: (params?: any) => api.get<TestCase[]>('/testcases', { params }),
  getById: (id: string) => api.get<TestCase>(`/testcases/${id}`),
  create: (data: Partial<TestCase>) => api.post<TestCase>('/testcases', data),
  update: (id: string, data: Partial<TestCase>) => api.put<TestCase>(`/testcases/${id}`, data),
  delete: (id: string) => api.delete(`/testcases/${id}`),
  duplicate: (id: string) => api.post<TestCase>(`/testcases/${id}/duplicate`, {}),
  validate: (dslJson: string) => api.post('/testcases/validate', { dslJson }),
  publish: (id: string) => api.post(`/testcases/${id}/publish`, {}),
  getVersions: (id: string) => api.get(`/testcases/${id}/versions`),
}

// ===================== 测试运行 API =====================
export const runApi = {
  getAll: (params?: any) => api.get<Run[]>('/runs', { params }),
  getById: (id: string) => api.get<Run>(`/runs/${id}`),
  create: (data: any) => api.post<Run>('/runs', data),
  delete: (id: string) => api.delete(`/runs/${id}`),

  // 基于意图文本创建运行（snapshotId 非空时走 Plan IR 新管线）
  createByIntent: (intentText: string, projectId?: string, snapshotIds?: string[]) => api.post<Run>('/runs', {
    projectId: projectId || 'default-project',
    intentText,
    triggeredBy: 'chat',
    snapshotId: snapshotIds && snapshotIds.length > 0 ? snapshotIds[0] : undefined,
    saveAsTestCase: true,
  }),

  // 步骤结果
  getSteps: (runId: string) => api.get<StepResult[]>(`/runs/${runId}/steps`),

  // 网络请求
  getNetworkRequests: (runId: string) => api.get<NetworkRequest[]>(`/runs/${runId}/network`),

  // 工件
  getArtifacts: (runId: string) => api.get<Artifact[]>(`/runs/${runId}/artifacts`),

  // 运行摘要
  getSummary: (runId: string) => api.get<RunSummary>(`/runs/${runId}/summary`),
}

// ===================== 步骤结果 API =====================
export const stepResultApi = {
  getByRunId: (runId: string) => api.get<StepResult[]>(`/runs/${runId}/steps`),
}

// ===================== 工件 API =====================
export const artifactApi = {
  getByRunId: (runId: string) => api.get<Artifact[]>(`/runs/${runId}/artifacts`),
  getAll: (params?: any) => api.get<Artifact[]>('/artifacts', { params }),
  download: (artifactId: string) => api.get(`/artifacts/${artifactId}/download`),
  preview: (artifactId: string) => api.get(`/artifacts/${artifactId}/preview`),
  delete: (artifactId: string) => api.delete(`/artifacts/${artifactId}`),
}

// ===================== Chat API =====================
export const chatApi = {
  getSessions: () => api.get('/chat/sessions'),
  createSession: (name: string, projectId?: string) => api.post('/chat/sessions', { projectId: projectId || 'default-project', title: name }),
  updateSession: (sessionId: string, data: any) => api.put(`/chat/sessions/${sessionId}`, data),
  deleteSession: (sessionId: string) => api.delete(`/chat/sessions/${sessionId}`),

  getMessages: (sessionId: string) => api.get(`/chat/sessions/${sessionId}/messages`),
  sendMessage: (sessionId: string, content: string, selectedUrl?: string | null, snapshotIds?: string[]) => api.post(`/chat/sessions/${sessionId}/send`, { message: content, testUrl: selectedUrl, snapshotIds }),

  // 保存助手消息（包含DSL）
  saveAssistantMessage: (sessionId: string, content: string, dslJson?: string, runId?: string) =>
    api.post(`/chat/sessions/${sessionId}/messages`, {
      role: 'assistant',
      content,
      dslJson,
      runId,
    }),

  // 从消息中保存DSL作为测试用例
  saveDslAsTestCase: (messageId: string, projectId: string, testCaseName: string, dslJson: string) =>
    api.post(`/chat/messages/${messageId}/save-as-testcase`, {
      projectId,
      testCaseName,
      dslJson, // 支持编辑后的DSL
    }),

  generateDsl: (intentText: string, projectId?: string) => api.post('/chat/generate-dsl', { intentText, projectId }),

  // 批量保存测试用例
  batchSaveTestCases: (sessionId: string, projectId: string, testCases: any[]) =>
    api.post(`/chat/sessions/${sessionId}/batch-save-testcases`, {
      projectId,
      testCases,
    }),
}

// ===================== LLM API =====================
export const llmApi = {
  generateDsl: (intent: string) => api.post('/llm/generate-dsl', { intent }),
  chat: (intent: string) => api.post<{ content: string }>('/llm/chat', { intent }),
}

// ===================== Prompt API =====================
export const promptApi = {
  getAll: () => api.get('/prompts'),
  getById: (id: string) => api.get(`/prompts/${id}`),
  create: (data: any) => api.post('/prompts', data),
  update: (id: string, data: any) => api.put(`/prompts/${id}`, data),
  delete: (id: string) => api.delete(`/prompts/${id}`),
  setDefault: (id: string) => api.post(`/prompts/${id}/set-default`, {}),
}

// ===================== LLM Settings API =====================
export const llmSettingsApi = {
  get: () => api.get<LLMSettings>('/llm-settings'),
  update: (data: Partial<LLMSettings>) => api.put<LLMSettings>('/llm-settings', data),
  test: () => api.post('/llm-settings/test', {}),
  getStats: () => api.get('/llm-settings/stats'),
}

// ===================== 录制 API =====================
export const recordingApi = {
  // 开始录制
  start: (data: { projectId: string; name: string; targetUrl: string; goal?: string; options?: any }) =>
    api.post('/recordings/start', data),

  // 停止录制
  stop: (id: string, data?: { captureSnapshots?: boolean; goalOverride?: string }) =>
    api.post(`/recordings/${id}/stop`, data || {}),

  // AI 加固
  harden: (id: string, data?: { goalOverride?: string; maxSteps?: number; includeNetworkAssertions?: boolean; enableBoundaryTests?: boolean; dataProfile?: Record<string, string> }) =>
    api.post(`/recordings/${id}/harden`, data || {}),

  // 获取录制详情
  getById: (id: string) => api.get(`/recordings/${id}`),

  // 获取录制 manifest（包含用户步骤）
  getManifest: (id: string) => api.get(`/recordings/${id}/manifest`),

  // 列表录制
  list: (params?: { projectId?: string; status?: string }) =>
    api.get('/recordings', { params }),

  // 删除录制
  delete: (id: string) => api.delete(`/recordings/${id}`),
}

// ===================== 页面快照 API =====================
export const snapshotApi = {
  // 查询所有快照列表
  getAll: () => api.get<PageSnapshot[]>('/snapshots/list'),

  // 采集页面快照
  capture: (runId: string, projectId: string, sessionId?: string) =>
    api.post<PageSnapshot>('/snapshots/capture', { runId, projectId, sessionId }),

  // 查询快照
  getById: (snapshotId: string) => api.get<PageSnapshot>(`/snapshots/${snapshotId}`),

  // 获取快照详细信息（包含所有结构信息）
  getSummary: (snapshotId: string) => api.get<SnapshotSummary>(`/snapshots/${snapshotId}/summary`),

  // 获取网络请求摘要
  getNetworkSummary: (snapshotId: string) => api.get(`/snapshots/${snapshotId}/network-summary`),

  // 获取控制台日志
  getConsoleLogs: (snapshotId: string) => api.get<string[]>(`/snapshots/${snapshotId}/console-logs`),

  // 按项目查询快照
  getByProjectId: (projectId: string, params?: any) =>
    api.get<PageSnapshot[]>(`/snapshots/project/${projectId}`, { params }),

  // 按会话查询快照
  getBySessionId: (sessionId: string) => api.get<PageSnapshot[]>(`/snapshots/session/${sessionId}`),

  // 按URL查询最新快照
  getLatestByUrl: (projectId: string, url: string) =>
    api.get<PageSnapshot>(`/snapshots/latest`, { params: { projectId, url } }),

  // 查询URL的所有版本
  getVersionsByUrl: (projectId: string, url: string) =>
    api.get<PageSnapshot[]>(`/snapshots/versions`, { params: { projectId, url } }),

  // 对比两个快照
  compare: (snapshotId1: string, snapshotId2: string) =>
    api.get(`/snapshots/compare`, { params: { id1: snapshotId1, id2: snapshotId2 } }),

  // 获取项目统计
  getProjectStats: (projectId: string) => api.get<SnapshotStats>(`/snapshots/project/${projectId}/stats`),

  // 删除快照
  delete: (snapshotId: string) => api.delete(`/snapshots/${snapshotId}`),

  // 批量删除
  deleteBatch: (snapshotIds: string[]) => api.post('/snapshots/batch-delete', { ids: snapshotIds }),

  // 导入外部快照 JSON 文件
  importSnapshot: (file: File, projectId: string) => {
    const formData = new FormData()
    formData.append('file', file)
    formData.append('projectId', projectId)
    return api.post<PageSnapshot>('/snapshots/import', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 60000,
    })
  },
}

// ===================== System API =====================
export const systemApi = {
  // 队列
  getQueueStats: () => api.get<QueueStats>('/system/queue/stats'),
  pauseQueue: () => api.post('/system/queue/pause', {}),
  resumeQueue: () => api.post('/system/queue/resume', {}),

  // Worker
  getWorkers: () => api.get<Worker[]>('/system/workers'),

  // 全局设置
  getSettings: () => api.get('/system/settings'),
  updateSettings: (data: any) => api.put('/system/settings', data),

  // API Keys
  getApiKeys: () => api.get('/system/api-keys'),
  createApiKey: (data: any) => api.post('/system/api-keys', data),
  deleteApiKey: (keyId: string) => api.delete(`/system/api-keys/${keyId}`),

  // 审计日志
  getAuditLogs: (params?: any) => api.get('/system/audit-logs', { params }),
}

// ===================== XMind 生成 API =====================
export const xmindApi = {
  // 手动生成（快照/录制/融合）
  generate: (data: {
    projectId: string
    sourceType: 'SNAPSHOT' | 'RECORDING' | 'COMBINED'
    snapshotIds?: string[]
    recordingIds?: string[]
    config?: { depth?: number; scenarioTypes?: string[]; customRequirements?: string }
  }) => api.post('/xmind/generate', data),

  // 批量 URL 生成
  generateBatch: (data: {
    projectId: string
    urls: string[]
    config?: { depth?: number; scenarioTypes?: string[]; customRequirements?: string }
  }) => api.post('/xmind/generate-batch', data),

  // 查询任务状态
  getTask: (taskId: string) => api.get(`/xmind/tasks/${taskId}`),

  // 获取用例树 JSON 预览
  getPreview: (taskId: string) => api.get(`/xmind/preview/${taskId}`),

  // 下载 .xmind 文件
  download: (taskId: string) => api.get(`/xmind/download/${taskId}`, {
    responseType: 'blob',
  }),

  // 获取项目任务列表
  listTasks: (projectId: string) => api.get(`/xmind/tasks`, { params: { projectId } }),

  // 删除任务
  deleteTask: (taskId: string) => api.delete(`/xmind/tasks/${taskId}`),

  // 需求文档上传生成
  generateFromDocument: (file: File, projectId: string, config?: {
    depth?: number; scenarioTypes?: string[]; customRequirements?: string
  }) => {
    const formData = new FormData()
    formData.append('file', file)
    formData.append('projectId', projectId)
    if (config?.depth) formData.append('depth', String(config.depth))
    if (config?.scenarioTypes) formData.append('scenarioTypes', config.scenarioTypes.join(','))
    if (config?.customRequirements) formData.append('customRequirements', config.customRequirements)
    return api.post('/xmind/generate-from-document', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 300000,
    })
  },
}

export default api
