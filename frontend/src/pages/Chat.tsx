import React, { useEffect, useState, useRef } from 'react'
import { Button, Select, Card, Tag, Tooltip, Spin, message, Upload } from 'antd'
import { MenuFoldOutlined, MenuUnfoldOutlined, ReloadOutlined, UploadOutlined } from '@ant-design/icons'
import { useSessionManagement } from '../hooks/useSessionManagement.ts'
import { SessionList, ChatArea } from '../components/index.ts'
import { projectApi, chatApi, snapshotApi } from '../api/index.ts'
import { Project, PageSnapshot } from '../types/index.ts'
import './Chat.css'

export const Chat: React.FC = () => {
  const {
    sessions,
    activeSessionId,
    setActiveSessionId,
    createSession,
    deleteSession,
    renameSession,
    updateMessages,
  } = useSessionManagement()

  const [sidebarCollapsed, setSidebarCollapsed] = useState(false)
  const [projects, setProjects] = useState<Project[]>([])
  const [selectedProject, setSelectedProject] = useState<string | null>(null)
  const [currentProject, setCurrentProject] = useState<Project | null>(null)
  const [loadingProjects, setLoadingProjects] = useState(true)

  const [unsavedTestCases, setUnsavedTestCases] = useState<any[]>([])
  const [savingTestCases, setSavingTestCases] = useState(false)
  const [snapshots, setSnapshots] = useState<PageSnapshot[]>([])
  const [selectedSnapshotIds, setSelectedSnapshotIds] = useState<string[]>([])
  const [snapshotsLoading, setSnapshotsLoading] = useState(false)
  const [importLoading, setImportLoading] = useState(false)
  const inputBoxRef = useRef<any>(null)

  // 加载项目列表
  useEffect(() => {
    const loadProjects = async () => {
      try {
        const res = await projectApi.getAll()
        setProjects(res.data)
        if (res.data.length > 0) {
          setSelectedProject(res.data[0].id)
          setCurrentProject(res.data[0]) // 设置当前项目信息
        }
      } catch (error) {
        console.error('Failed to load projects:', error)
      } finally {
        setLoadingProjects(false)
      }
    }
    loadProjects()
  }, [])

  // 当选择会话时，从数据库加载历史消息
  useEffect(() => {
    if (!activeSessionId) return

    const loadSessionMessages = async () => {
      try {
        const res = await chatApi.getMessages(activeSessionId)
        const messages = res.data

        // 将数据库消息转换为前端格式
        const formattedMessages = messages.map((msg: any) => ({
          id: msg.id,
          role: msg.role,
          content: msg.content,
          timestamp: new Date(msg.createdAt).getTime(),
          run_id: msg.runId,
          dslJson: msg.dslJson || extractDslFromContent(msg.role, msg.content),
        }))

        // 按时间戳升序排列确保顺序正确（最早的在前，最新的在后）
        formattedMessages.sort((a: any, b: any) => a.timestamp - b.timestamp)

        // 更新前端状态
        updateMessages(activeSessionId, formattedMessages)
      } catch (error) {
        console.error('Failed to load session messages:', error)
      }
    }

    loadSessionMessages()
  }, [activeSessionId, updateMessages])

  // 扩展 createSession 以在后端创建会话
  const handleCreateSession = async () => {
    try {
      if (!selectedProject) {
        message.warning('请先选择项目')
        return
      }

      // 在后端创建会话
      const sessionName = `对话 ${sessions.length + 1}`
      const res = await chatApi.createSession(sessionName, selectedProject)
      const backendSession = res.data

      // 在前端也创建一个对应的会话（使用后端返回的 ID）
      createSession(backendSession.id)
      message.success('会话已创建')
    } catch (error) {
      message.error('创建会话失败')
      console.error('Failed to create session:', error)
    }
  }

  // 扩展 deleteSession 以在后端删除会话
  const handleDeleteSession = async (sessionId: string) => {
    try {
      await chatApi.deleteSession(sessionId)
      deleteSession(sessionId)
      message.success('会话已删除')
    } catch (error) {
      message.error('删除会话失败')
      console.error('Failed to delete session:', error)
    }
  }

  // 扩展 renameSession 以在后端更新会话标题
  const handleRenameSession = async (sessionId: string, newTitle: string) => {
    try {
      await chatApi.updateSession(sessionId, { title: newTitle })
      renameSession(sessionId, newTitle)
      message.success('会话已重命名')
    } catch (error) {
      message.error('重命名会话失败')
      console.error('Failed to rename session:', error)
    }
  }

  const activeSession = sessions.find((s) => s.id === activeSessionId) || null

  const handleMessagesChange = (messages: any[]) => {
    updateMessages(activeSessionId, messages)
  }

  // 处理项目选择变更，加载快照
  const handleProjectChange = async (projectId: string | null) => {
    setSelectedProject(projectId)
    setSnapshots([])
    setSelectedSnapshotIds([])

    if (!projectId) {
      setCurrentProject(null)
      return
    }

    // 查找当前选择的项目信息
    const project = projects.find((p) => p.id === projectId)
    setCurrentProject(project || null)

    // 加载项目的快照列表
    setSnapshotsLoading(true)
    try {
      const snapshotRes = await snapshotApi.getByProjectId(projectId)
      const loadedSnapshots = snapshotRes.data || []
      setSnapshots(loadedSnapshots)
    } catch (error) {
      console.error('加载快照列表失败:', error)
    } finally {
      setSnapshotsLoading(false)
    }
  }

  // 添加未保存的测试用例到列表
  const addUnsavedTestCase = (testCase: any) => {
    setUnsavedTestCases((prev) => [...prev, testCase])
  }

  // 切换快照选中状态（下拉框 onChange）
  const handleSnapshotChange = (values: string[]) => {
    setSelectedSnapshotIds(values)
  }

  // 刷新快照列表
  const handleRefreshSnapshots = async () => {
    if (!selectedProject) return
    setSnapshotsLoading(true)
    try {
      const snapshotRes = await snapshotApi.getByProjectId(selectedProject)
      setSnapshots(snapshotRes.data || [])
      message.success('快照列表已刷新')
    } catch (error) {
      console.error('刷新快照列表失败:', error)
    } finally {
      setSnapshotsLoading(false)
    }
  }

  // 导入外部快照 JSON 文件
  const handleImportSnapshot = async (file: File) => {
    if (!selectedProject) {
      message.warning('请先选择项目')
      return false
    }
    if (!file.name.endsWith('.json')) {
      message.error('仅支持 .json 格式文件')
      return false
    }
    if (file.size > 10 * 1024 * 1024) {
      message.error('文件大小不能超过 10MB')
      return false
    }

    setImportLoading(true)
    try {
      const res = await snapshotApi.importSnapshot(file, selectedProject)
      message.success(`快照导入成功: ${res.data.title || res.data.url}`)
      // 自动刷新快照列表
      const snapshotRes = await snapshotApi.getByProjectId(selectedProject)
      setSnapshots(snapshotRes.data || [])
    } catch (error: any) {
      console.error('导入快照失败:', error)
      const errorMsg = error?.response?.data?.message || '导入快照失败'
      message.error(errorMsg)
    } finally {
      setImportLoading(false)
    }
    return false
  }

  // 批量保存所有未保存的测试用例
  const handleBatchSaveTestCases = async () => {
    if (unsavedTestCases.length === 0) {
      message.warning('没有未保存的测试用例')
      return
    }

    if (!selectedProject) {
      message.error('请先选择项目')
      return
    }

    if (!activeSessionId) {
      message.error('请先创建或选择对话会话')
      return
    }

    setSavingTestCases(true)
    try {
      const response = await chatApi.batchSaveTestCases(activeSessionId, selectedProject, unsavedTestCases)

      const { savedCount, failedCount, message: msgText } = response.data
      message.success(`${msgText} (成功: ${savedCount}, 失败: ${failedCount})`)

      // 清空已保存的测试用例
      setUnsavedTestCases([])
      console.log('批量保存测试用例成功:', { sessionId: activeSessionId, projectId: selectedProject, count: savedCount })
    } catch (error) {
      console.error('批量保存失败:', error)
      message.error('批量保存测试用例失败')
    } finally {
      setSavingTestCases(false)
    }
  }

  return (
    <div className="chat-page">
      {/* 侧边栏 */}
      <div className={`chat-sidebar ${sidebarCollapsed ? 'collapsed' : ''}`}>
        <div className="sidebar-header">
          <Button
            type="text"
            icon={sidebarCollapsed ? <MenuUnfoldOutlined /> : <MenuFoldOutlined />}
            onClick={() => setSidebarCollapsed(!sidebarCollapsed)}
          />
        </div>
        <SessionList
          sessions={sessions}
          activeSessionId={activeSessionId}
          onSelectSession={setActiveSessionId}
          onCreateSession={handleCreateSession}
          onDeleteSession={handleDeleteSession}
          onRenameSession={handleRenameSession}
          collapsed={sidebarCollapsed}
        />
      </div>

      {/* 主聊天区域 */}
      <div className="chat-main">
        {/* 顶部控制区域 */}
        <div className="chat-controls">
          {/* 项目选择器 */}
          <Card style={{ marginBottom: '12px' }} size="small">
            <div style={{ display: 'flex', gap: '12px', alignItems: 'center' }}>
              <label style={{ margin: 0, fontWeight: 500 }}>选择测试项目:</label>
              <Select
                loading={loadingProjects}
                style={{ flex: 1, minWidth: '200px' }}
                placeholder="选择项目"
                value={selectedProject}
                onChange={handleProjectChange}
                options={projects.map((p) => ({
                  label: p.name,
                  value: p.id,
                }))}
              />
            </div>
          </Card>

          {/* 项目 URL 信息卡片 */}
          {currentProject && (
            <Card style={{ marginBottom: '12px', backgroundColor: '#fafafa' }} size="small">
              <div style={{ marginBottom: '6px', fontWeight: 500, fontSize: '12px' }}>项目信息:</div>
              {currentProject.baseUrl && (
                <div style={{ marginBottom: '4px', fontSize: '12px' }}>
                  <strong>Base URL:</strong>
                  <code style={{ marginLeft: '6px', padding: '2px 6px', backgroundColor: '#f0f0f0', borderRadius: '2px', fontSize: '11px' }}>
                    {currentProject.baseUrl}
                  </code>
                </div>
              )}
              {currentProject.allowedDomains && currentProject.allowedDomains.length > 0 && (
                <div style={{ fontSize: '12px' }}>
                  <strong>允许的域名:</strong>
                  <span style={{ marginLeft: '6px', fontSize: '11px' }}>
                    {currentProject.allowedDomains.join(', ')}
                  </span>
                </div>
              )}
            </Card>
          )}

          {/* 快照选择下拉框 */}
          {selectedProject && (
            <Card size="small" style={{ marginBottom: '12px' }}>
              <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                <label style={{ margin: 0, fontWeight: 500, fontSize: '13px', whiteSpace: 'nowrap' }}>
                  页面快照:
                </label>
                <Select
                  mode="multiple"
                  allowClear
                  style={{ flex: 1 }}
                  placeholder={snapshotsLoading ? '加载中...' : (snapshots.length === 0 ? '暂无快照' : '选择页面快照（可多选）')}
                  value={selectedSnapshotIds}
                  onChange={handleSnapshotChange}
                  loading={snapshotsLoading}
                  disabled={snapshotsLoading || snapshots.length === 0}
                  maxTagCount="responsive"
                  optionFilterProp="label"
                  options={snapshots.map((snap) => ({
                    label: snap.title || snap.url,
                    value: snap.id,
                    title: snap.url,
                  }))}
                  optionRender={(option) => {
                    const snap = snapshots.find((s) => s.id === option.value)
                    return (
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '2px', padding: '2px 0' }}>
                        <div style={{ fontSize: '13px', fontWeight: 500 }}>
                          {snap?.title || snap?.url}
                        </div>
                        <div style={{ fontSize: '11px', color: '#999', display: 'flex', gap: '6px', alignItems: 'center' }}>
                          <span style={{ maxWidth: '200px', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                            {snap?.url}
                          </span>
                          {snap?.totalElements != null && (
                            <Tag style={{ fontSize: '10px', lineHeight: '16px', padding: '0 4px', margin: 0 }}>
                              {snap.totalElements} 元素
                            </Tag>
                          )}
                          {snap?.formCount != null && snap.formCount > 0 && (
                            <Tag color="green" style={{ fontSize: '10px', lineHeight: '16px', padding: '0 4px', margin: 0 }}>
                              {snap.formCount} 表单
                            </Tag>
                          )}
                        </div>
                      </div>
                    )
                  }}
                />
                <Upload
                  accept=".json"
                  showUploadList={false}
                  beforeUpload={(file) => {
                    handleImportSnapshot(file)
                    return false
                  }}
                >
                  <Tooltip title="导入快照 JSON">
                    <Button
                      type="text"
                      size="small"
                      icon={<UploadOutlined />}
                      loading={importLoading}
                    />
                  </Tooltip>
                </Upload>
                <Tooltip title="刷新快照列表">
                  <Button
                    type="text"
                    size="small"
                    icon={<ReloadOutlined />}
                    loading={snapshotsLoading}
                    onClick={handleRefreshSnapshots}
                  />
                </Tooltip>
              </div>
            </Card>
          )}
          {snapshotsLoading && snapshots.length === 0 && (
            <Card size="small" style={{ marginBottom: '12px', textAlign: 'center' }}>
              <Spin size="small" />
              <span style={{ marginLeft: '8px', fontSize: '12px', color: '#999' }}>加载快照列表...</span>
            </Card>
          )}
        </div>

        {/* 聊天区域 - 占主要空间 */}
        <ChatArea
          session={activeSession}
          projectId={selectedProject}
          selectedSnapshotIds={selectedSnapshotIds}
          onMessagesChange={handleMessagesChange}
          onTestCaseGenerated={addUnsavedTestCase}
          inputBoxRef={inputBoxRef}
        />

        {/* 底部功能区域 */}
        <div className="chat-footer">
          {/* 批量保存卡片 */}
          {unsavedTestCases.length > 0 && (
            <Card
              style={{
                marginBottom: '12px',
                backgroundColor: '#fafafa',
                border: '1px solid #d9d9d9',
              }}
              size="small"
            >
              <div
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  gap: '12px',
                }}
              >
                <div>
                  <span style={{ fontWeight: 500, marginRight: '8px', fontSize: '12px' }}>
                    您有 {unsavedTestCases.length} 个未保存的测试用例
                  </span>
                  <span style={{ fontSize: '11px', color: '#999' }}>
                    点击批量保存将所有用例保存到数据库
                  </span>
                </div>
                <Button
                  type="primary"
                  size="small"
                  loading={savingTestCases}
                  onClick={handleBatchSaveTestCases}
                  style={{ backgroundColor: '#52c41a', minWidth: '80px' }}
                >
                  批量保存
                </Button>
              </div>
            </Card>
          )}
        </div>
      </div>
    </div>
  )
}

/**
 * 从消息内容中提取 DSL JSON（兜底逻辑）
 * 当数据库中 dslJson 为空时，尝试从 content 文本中提取
 */
function extractDslFromContent(role: string, content: string): string | undefined {
  if (role !== 'assistant' || !content) return undefined

  try {
    // 尝试匹配 ```json ... ``` 代码块
    const codeBlockMatch = content.match(/```(?:json)?\s*(\{[\s\S]*?\})\s*```/)
    if (codeBlockMatch) {
      const json = JSON.parse(codeBlockMatch[1])
      if (json.steps && Array.isArray(json.steps) && json.steps.length > 0) {
        return codeBlockMatch[1]
      }
    }

    // 尝试匹配独立的 JSON 对象
    const jsonStart = content.indexOf('{')
    const jsonEnd = content.lastIndexOf('}')
    if (jsonStart >= 0 && jsonEnd > jsonStart) {
      const candidate = content.substring(jsonStart, jsonEnd + 1)
      const json = JSON.parse(candidate)
      if (json.steps && Array.isArray(json.steps) && json.steps.length > 0) {
        return candidate
      }
    }
  } catch {
    // JSON 解析失败
  }
  return undefined
}
