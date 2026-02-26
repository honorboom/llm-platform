import React, { useState, useEffect } from 'react'
import { Card, Input, Button, Table, Empty, message, Tag, Spin, Collapse, Divider, Space, Tooltip, Modal } from 'antd'
import { DeleteOutlined, RobotOutlined, DownloadOutlined, EyeOutlined, SaveOutlined, CloseCircleOutlined, SyncOutlined, ExportOutlined } from '@ant-design/icons'
import ReactMarkdown from 'react-markdown'
import { snapshotApi, projectApi, pageApi, testCaseApi, llmApi } from '../api/index.ts'
import { PageSnapshot } from '../types/index.ts'
import './SnapshotManager.css'

interface SnapshotWithDetails extends PageSnapshot {
  elements?: any[]
  forms?: any[]
  links?: any[]
}

export const SnapshotManager: React.FC<{ projectId?: string }> = ({ projectId }) => {
  const [inputUrl, setInputUrl] = useState('')
  const [loading, setLoading] = useState(false)
  const [snapshots, setSnapshots] = useState<SnapshotWithDetails[]>([])
  const [expandedSnapshots, setExpandedSnapshots] = useState<Set<string>>(new Set())
  const [analysisText, setAnalysisText] = useState<string>('')
  const [analysisLoading, setAnalysisLoading] = useState(false)
  const [currentAnalysisSnapshotId, setCurrentAnalysisSnapshotId] = useState<string>('')
  const [analysisSaved, setAnalysisSaved] = useState(false)
  const [exportModalVisible, setExportModalVisible] = useState(false)
  const [exportDslJson, setExportDslJson] = useState('')
  const [exportTestCaseName, setExportTestCaseName] = useState('')
  const [exportSaving, setExportSaving] = useState(false)
  const [exportLoading, setExportLoading] = useState(false)
  const [analysisDslJson, setAnalysisDslJson] = useState<string>('')

  // 页面加载时从数据库加载已有快照
  useEffect(() => {
    if (!projectId) return
    const loadSnapshots = async () => {
      try {
        const res = await pageApi.list(projectId)
        const pages = res.data?.pages || []
        // 转换为 SnapshotWithDetails 格式
        const loaded: SnapshotWithDetails[] = pages.map((p: any) => ({
          id: p.snapshotId,
          url: p.url,
          title: p.title,
          description: p.description || '',
          totalElements: p.elementCount,
          formCount: p.formCount,
          linkCount: p.linkCount,
          version: p.version,
          createdAt: p.createdAt,
        } as SnapshotWithDetails))
        setSnapshots(loaded)
      } catch (error) {
        console.error('加载快照列表失败:', error)
      }
    }
    loadSnapshots()
  }, [projectId])

  // 导出快照为 JSON
  const handleExportJson = async (snapshotId: string) => {
    try {
      const res = await pageApi.getDetail(snapshotId)
      const data = res.data
      const jsonStr = JSON.stringify(data, null, 2)
      const blob = new Blob([jsonStr], { type: 'application/json' })
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `snapshot-${snapshotId}.json`
      a.click()
      URL.revokeObjectURL(url)
      message.success('快照 JSON 已导出')
    } catch (error) {
      console.error('导出快照失败:', error)
      message.error('导出快照失败')
    }
  }

  // 解包嵌套结构（后端返回 { elements: [...] } 或直接 [...]）
  const unwrap = (data: any, key: string) =>
    Array.isArray(data) ? data : (data?.[key] || [])

  // 分析页面（支持强制刷新）
  const doAnalyze = async (url: string, forceRefresh: boolean = false) => {
    if (!url.trim()) {
      message.warning('请输入有效的 URL')
      return
    }

    if (!projectId) {
      message.warning('请先选择项目')
      return
    }

    setLoading(true)
    setAnalysisLoading(true)
    setAnalysisText('')
    setCurrentAnalysisSnapshotId('')
    setAnalysisSaved(false)
    setAnalysisDslJson('')
    try {
      // 调用后端分析 API
      const response = await projectApi.analyzePageSnapshot(url, projectId, forceRefresh)
      const newSnapshot = response.data

      message.success(`页面分析完成！发现 ${newSnapshot.elementCount || 0} 个元素`)

      // 设置 LLM 分析文本（仅在顶部卡片展示，不自动关联到快照）
      if (newSnapshot.description) {
        setAnalysisText(newSnapshot.description)
        setCurrentAnalysisSnapshotId(newSnapshot.snapshotId)
        setAnalysisSaved(false)

        // 从分析文本中提取 DSL JSON
        const dsl = extractDslJsonFromText(newSnapshot.description)
        if (dsl) {
          try {
            setAnalysisDslJson(JSON.stringify(JSON.parse(dsl), null, 2))
          } catch {
            setAnalysisDslJson(dsl)
          }
        } else {
          setAnalysisDslJson('')
        }
      }

      // 直接从分析结果构建快照详情（description 初始为空，需用户手动保存）
      const snapshotDetail: SnapshotWithDetails = {
        id: newSnapshot.snapshotId,
        url: newSnapshot.url,
        title: newSnapshot.title,
        description: '',
        totalElements: newSnapshot.elementCount,
        formCount: newSnapshot.formCount,
        linkCount: newSnapshot.linkCount,
        elements: unwrap(newSnapshot.elements, 'elements'),
        forms: unwrap(newSnapshot.forms, 'forms'),
        links: unwrap(newSnapshot.links, 'links'),
        createdAt: new Date().toISOString(),
      }

      if (forceRefresh) {
        // 强制刷新时替换同 URL 的旧快照
        setSnapshots((prev) => {
          const filtered = prev.filter((s) => s.url !== url)
          return [snapshotDetail, ...filtered]
        })
      } else {
        // 新增快照到列表
        setSnapshots((prev) => [snapshotDetail, ...prev])
      }
      setInputUrl('')

      console.log('页面快照分析完成:', {
        snapshotId: newSnapshot.snapshotId,
        url,
        elements: newSnapshot.elementCount,
        forms: newSnapshot.formCount,
        links: newSnapshot.linkCount,
        forceRefresh,
      })
    } catch (error) {
      console.error('页面分析失败:', error)
      message.error('页面分析失败，请检查 URL 是否正确')
    } finally {
      setLoading(false)
      setAnalysisLoading(false)
    }
  }

  // 新建分析（输入框触发）
  const handleAnalyzeUrl = () => doAnalyze(inputUrl)

  // 重新分析已有快照（强制刷新，跳过缓存）
  const handleReanalyze = (url: string) => doAnalyze(url, true)

  // 删除快照
  const handleDeleteSnapshot = async (snapshotId: string) => {
    try {
      await snapshotApi.delete(snapshotId)
      setSnapshots((prev) => prev.filter((s) => s.id !== snapshotId))
      message.success('快照已删除')
    } catch (error) {
      console.error('删除快照失败:', error)
      message.error('删除快照失败')
    }
  }

  // 从快照数据构建 LLM 提示词
  const buildIntentFromSnapshot = (snapshot: SnapshotWithDetails, elements: any[], forms: any[], links: any[]): string => {
    const lines: string[] = []
    lines.push('请基于以下页面快照数据，生成一个完整的E2E测试用例DSL JSON。只输出JSON，不要包含任何说明文字。')
    lines.push('')
    lines.push(`页面URL: ${snapshot.url}`)
    lines.push(`页面标题: ${snapshot.title || '未知'}`)
    lines.push('')

    if (elements.length > 0) {
      lines.push('可交互元素:')
      for (const el of elements.slice(0, 30)) {
        lines.push(`- [${el.type}] ${el.label || el.id || '无标签'}, selector: ${el.selector}`)
      }
      if (elements.length > 30) {
        lines.push(`... 还有 ${elements.length - 30} 个元素`)
      }
      lines.push('')
    }

    if (forms.length > 0) {
      lines.push('表单:')
      for (const form of forms) {
        const fieldCount = form.fieldIds ? form.fieldIds.length : 0
        lines.push(`- ${form.name || '未命名表单'}, selector: ${form.selector}, 字段数: ${fieldCount}`)
      }
      lines.push('')
    }

    if (links.length > 0) {
      lines.push('导航链接:')
      for (const link of links.slice(0, 15)) {
        lines.push(`- ${link.text || '无文本'}, href: ${link.href}`)
      }
      if (links.length > 15) {
        lines.push(`... 还有 ${links.length - 15} 个链接`)
      }
      lines.push('')
    }

    return lines.join('\n')
  }

  // 从 LLM 响应文本中提取 DSL JSON
  const extractDslJsonFromText = (text: string): string | null => {
    try {
      // 尝试匹配 ```json ... ``` 代码块
      const codeBlockMatch = text.match(/```(?:json)?\s*(\{[\s\S]*\})\s*```/)
      if (codeBlockMatch) {
        JSON.parse(codeBlockMatch[1])
        return codeBlockMatch[1]
      }

      // 尝试匹配独立的 JSON 对象
      const jsonStart = text.indexOf('{')
      const jsonEnd = text.lastIndexOf('}')
      if (jsonStart >= 0 && jsonEnd > jsonStart) {
        const candidate = text.substring(jsonStart, jsonEnd + 1)
        JSON.parse(candidate)
        return candidate
      }
    } catch {
      // JSON 解析失败
    }
    return null
  }

  // 导出快照到测试用例（调用 LLM 生成 DSL）
  const handleExportDslToTestCase = async (record: SnapshotWithDetails) => {
    setExportTestCaseName(record.title ? `${record.title} - 自动化测试` : '快照导出用例')
    setExportSaving(false)
    setExportDslJson('')
    setExportModalVisible(true)
    setExportLoading(true)

    try {
      // 如果没有详情数据，先加载
      let elements = Array.isArray(record.elements) ? record.elements : []
      let forms = Array.isArray(record.forms) ? record.forms : []
      let links = Array.isArray(record.links) ? record.links : []

      if (elements.length === 0 && (record.totalElements || 0) > 0) {
        const res = await pageApi.getDetail(record.id)
        const data = res.data
        elements = unwrap(data.elements, 'elements')
        forms = unwrap(data.forms, 'forms')
        links = unwrap(data.links, 'links')
      }

      // 构建提示词并调用 LLM 生成 DSL
      const intentText = buildIntentFromSnapshot(record, elements, forms, links)
      const res = await llmApi.chat(intentText)
      const responseText = res.data?.content || ''

      // 从 LLM 响应中提取 DSL JSON
      const dslJson = extractDslJsonFromText(responseText)
      if (dslJson) {
        // 格式化 JSON
        try {
          setExportDslJson(JSON.stringify(JSON.parse(dslJson), null, 2))
        } catch {
          setExportDslJson(dslJson)
        }
      } else {
        message.warning('LLM 未返回有效的 DSL JSON，请手动编辑')
        setExportDslJson(responseText)
      }
    } catch (error) {
      console.error('生成 DSL 失败:', error)
      message.error('生成 DSL 失败，请重试')
    } finally {
      setExportLoading(false)
    }
  }

  // 保存导出的 DSL 为测试用例
  const handleSaveExportedDsl = async () => {
    if (!exportTestCaseName.trim()) {
      message.error('请输入测试用例名称')
      return
    }

    try {
      JSON.parse(exportDslJson)
    } catch {
      message.error('DSL JSON 格式错误，请检查后重试')
      return
    }

    setExportSaving(true)
    try {
      await testCaseApi.create({
        projectId: projectId || '',
        name: exportTestCaseName,
        dslJson: exportDslJson,
      })
      message.success(`测试用例已保存: ${exportTestCaseName}`)
      setExportModalVisible(false)
    } catch (error) {
      console.error('保存用例失败:', error)
      message.error('保存用例失败')
    } finally {
      setExportSaving(false)
    }
  }

  // 展开快照详情
  const toggleSnapshotDetail = (snapshotId: string) => {
    const newExpanded = new Set(expandedSnapshots)
    if (newExpanded.has(snapshotId)) {
      newExpanded.delete(snapshotId)
    } else {
      newExpanded.add(snapshotId)
    }
    setExpandedSnapshots(newExpanded)
  }

  // 表格列定义
  const columns = [
    {
      title: '页面标题',
      dataIndex: 'title',
      key: 'title',
      width: '20%',
      render: (text: string) => text || 'Untitled',
    },
    {
      title: 'URL',
      dataIndex: 'url',
      key: 'url',
      width: '35%',
      render: (text: string) => (
        <span style={{ fontSize: '12px', wordBreak: 'break-all' }}>{text}</span>
      ),
    },
    {
      title: '元素统计',
      key: 'elements',
      width: 120,
      render: (_: any, record: SnapshotWithDetails) => (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '4px', alignItems: 'flex-start' }}>
          <Tag color="blue" style={{ margin: 0 }}>元素: {record.totalElements || 0}</Tag>
          <Tag color="green" style={{ margin: 0 }}>表单: {record.formCount || 0}</Tag>
          <Tag color="orange" style={{ margin: 0 }}>链接: {record.linkCount || 0}</Tag>
        </div>
      ),
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: '15%',
      render: (date: string) => new Date(date).toLocaleString('zh-CN'),
    },
    {
      title: '操作',
      key: 'action',
      width: '15%',
      render: (_: any, record: SnapshotWithDetails) => (
        <Space>
          {record.description && (
            <Tooltip title="查看 AI 分析">
              <Button
                type="text"
                size="small"
                icon={<EyeOutlined />}
                onClick={() => {
                  const newExpanded = new Set(expandedSnapshots)
                  newExpanded.add(record.id)
                  setExpandedSnapshots(newExpanded)
                }}
              />
            </Tooltip>
          )}
          {record.description && (
            <Tooltip title="删除分析记录">
              <Button
                type="text"
                danger
                size="small"
                icon={<CloseCircleOutlined />}
                onClick={() => {
                  setSnapshots((prev) =>
                    prev.map((s) =>
                      s.id === record.id ? { ...s, description: '' } : s
                    )
                  )
                  message.success('分析记录已删除')
                }}
              />
            </Tooltip>
          )}
          <Tooltip title="导出 JSON">
            <Button
              type="text"
              size="small"
              icon={<DownloadOutlined />}
              onClick={() => handleExportJson(record.id)}
            />
          </Tooltip>
          <Tooltip title="重新分析（跳过缓存）">
            <Button
              type="text"
              size="small"
              icon={<SyncOutlined />}
              disabled={loading}
              onClick={() => handleReanalyze(record.url)}
            />
          </Tooltip>
          <Tooltip title="导出到用例">
            <Button
              type="text"
              size="small"
              icon={<ExportOutlined />}
              onClick={() => handleExportDslToTestCase(record)}
            />
          </Tooltip>
          <Tooltip title="删除">
            <Button
              type="text"
              danger
              size="small"
              icon={<DeleteOutlined />}
              onClick={() => handleDeleteSnapshot(record.id)}
            />
          </Tooltip>
        </Space>
      ),
    },
  ]

  return (
    <div>
      <Card title="新建快照分析" bordered={false} className="snapshot-manager-card">
        {/* 输入区域 */}
        <Space direction="vertical" style={{ width: '100%' }} size="large">
          {/* URL 输入框 */}
          <div style={{ background: '#fafafa', padding: '20px', borderRadius: '8px' }}>
            <label style={{ display: 'block', marginBottom: '10px', fontWeight: 500, fontSize: '14px' }}>
              输入要分析的 URL：
            </label>
            <div style={{ display: 'flex', gap: '12px', width: '100%' }}>
              <Input
                placeholder="例如: https://example.com/login"
                value={inputUrl}
                onChange={(e) => setInputUrl(e.target.value)}
                onPressEnter={handleAnalyzeUrl}
                disabled={loading}
                size="large"
                style={{ flex: 1 }}
              />
              <Button
                type="primary"
                size="large"
                onClick={handleAnalyzeUrl}
                loading={loading}
                disabled={!inputUrl.trim() || !projectId}
                style={{ minWidth: '120px' }}
              >
                {loading ? '分析中...' : '分析页面'}
              </Button>
            </div>
            <div style={{ marginTop: '8px', fontSize: '12px', color: '#999' }}>
              系统会使用 Playwright 打开浏览器分析页面，提取表单、按钮等交互元素，并调用 AI 进行智能分析
            </div>
          </div>

          {/* AI 智能分析输出框 */}
          {(analysisLoading || analysisText) && (
            <Card
              title={
                <span>
                  <RobotOutlined style={{ marginRight: '8px', color: '#1890ff' }} />
                  AI 智能分析
                </span>
              }
              extra={
                analysisText && !analysisLoading && currentAnalysisSnapshotId ? (
                  <Space>
                    <Button
                      type="primary"
                      icon={<ExportOutlined />}
                      onClick={async () => {
                        if (analysisDslJson) {
                          // 已提取到 DSL，直接打开弹窗
                          setExportDslJson(analysisDslJson)
                          try {
                            const dslObj = JSON.parse(analysisDslJson)
                            const name = dslObj?.metadata?.name || dslObj?.testcase?.name || ''
                            setExportTestCaseName(name || '智能分析用例')
                          } catch {
                            setExportTestCaseName('智能分析用例')
                          }
                          setExportSaving(false)
                          setExportModalVisible(true)
                          setExportLoading(false)
                        } else {
                          // 未提取到 DSL，从分析文本中重新提取或调用 LLM 生成
                          const dsl = extractDslJsonFromText(analysisText)
                          if (dsl) {
                            try {
                              const formatted = JSON.stringify(JSON.parse(dsl), null, 2)
                              setAnalysisDslJson(formatted)
                              setExportDslJson(formatted)
                              const dslObj = JSON.parse(formatted)
                              setExportTestCaseName(dslObj?.metadata?.name || dslObj?.testcase?.name || '智能分析用例')
                            } catch {
                              setExportDslJson(dsl)
                              setExportTestCaseName('智能分析用例')
                            }
                            setExportSaving(false)
                            setExportModalVisible(true)
                            setExportLoading(false)
                          } else {
                            // 查找当前快照信息用于生成 DSL
                            const snapshot = snapshots.find(s => s.id === currentAnalysisSnapshotId)
                            if (snapshot) {
                              setExportTestCaseName(snapshot.title ? `${snapshot.title} - 自动化测试` : '智能分析用例')
                              setExportDslJson('')
                              setExportModalVisible(true)
                              setExportLoading(true)
                              setExportSaving(false)
                              try {
                                let elements = Array.isArray(snapshot.elements) ? snapshot.elements : []
                                let forms = Array.isArray(snapshot.forms) ? snapshot.forms : []
                                let links = Array.isArray(snapshot.links) ? snapshot.links : []
                                if (elements.length === 0 && (snapshot.totalElements || 0) > 0) {
                                  const res = await pageApi.getDetail(snapshot.id)
                                  const data = res.data
                                  elements = unwrap(data.elements, 'elements')
                                  forms = unwrap(data.forms, 'forms')
                                  links = unwrap(data.links, 'links')
                                }
                                const intentText = buildIntentFromSnapshot(snapshot, elements, forms, links)
                                const res = await llmApi.chat(intentText)
                                const responseText = res.data?.content || ''
                                const genDsl = extractDslJsonFromText(responseText)
                                if (genDsl) {
                                  try {
                                    setExportDslJson(JSON.stringify(JSON.parse(genDsl), null, 2))
                                  } catch {
                                    setExportDslJson(genDsl)
                                  }
                                } else {
                                  message.warning('LLM 未返回有效的 DSL JSON，请手动编辑')
                                  setExportDslJson(responseText)
                                }
                              } catch (error) {
                                console.error('生成 DSL 失败:', error)
                                message.error('生成 DSL 失败')
                              } finally {
                                setExportLoading(false)
                              }
                            } else {
                              message.warning('未找到对应快照，无法生成 DSL')
                            }
                          }
                        }
                      }}
                    >
                      保存 DSL 为用例
                    </Button>
                    {analysisSaved ? (
                      <Tag color="success">已保存</Tag>
                    ) : (
                      <Button
                        icon={<SaveOutlined />}
                        onClick={() => {
                          setSnapshots((prev) =>
                            prev.map((s) =>
                              s.id === currentAnalysisSnapshotId
                                ? { ...s, description: analysisText }
                                : s
                            )
                          )
                          setAnalysisSaved(true)
                          message.success('AI 分析记录已保存到对应快照')
                        }}
                      >
                        保存分析记录
                      </Button>
                    )}
                  </Space>
                ) : null
              }
              bordered={false}
              className="analysis-output-card"
            >
              {analysisLoading && !analysisText ? (
                <div className="analysis-loading">
                  <Spin tip="AI 正在分析页面结构..." />
                </div>
              ) : (
                <div className="analysis-content">
                  <ReactMarkdown
                    components={{
                      p: ({ node, ...props }) => <p className="md-p" {...props} />,
                      ul: ({ node, ...props }) => <ul className="md-ul" {...props} />,
                      ol: ({ node, ...props }) => <ol className="md-ol" {...props} />,
                      li: ({ node, ...props }) => <li className="md-li" {...props} />,
                      code: ({ node, inline, ...props }) =>
                        inline ? (
                          <code className="md-code-inline" {...props} />
                        ) : (
                          <code className="md-code-block" {...props} />
                        ),
                      blockquote: ({ node, ...props }) => (
                        <blockquote className="md-blockquote" {...props} />
                      ),
                    }}
                  >
                    {analysisText}
                  </ReactMarkdown>
                </div>
              )}
            </Card>
          )}

          <Divider />

          {/* 快照列表 */}
          <div>
            <h3>📋 快照列表（共 {snapshots.length} 个）</h3>

            {snapshots.length === 0 ? (
              <Empty
                description="暂无快照，请输入 URL 进行分析"
                style={{ marginTop: '40px' }}
              />
            ) : (
              <Table
                columns={columns}
                dataSource={snapshots}
                rowKey="id"
                pagination={{ pageSize: 5 }}
                size="small"
                expandable={{
                  expandedRowKeys: Array.from(expandedSnapshots),
                  onExpandedRowsChange: (keys) => {
                    setExpandedSnapshots(new Set(keys as string[]))
                  },
                  expandedRowRender: (record: SnapshotWithDetails) => (
                    <SnapshotDetails snapshot={record} />
                  ),
                }}
              />
            )}
          </div>
        </Space>
      </Card>

      {/* 导出 DSL 到用例弹窗 */}
      <Modal
        title="导出 DSL 到测试用例"
        open={exportModalVisible}
        onOk={handleSaveExportedDsl}
        onCancel={() => setExportModalVisible(false)}
        confirmLoading={exportSaving}
        okText="保存为用例"
        cancelText="取消"
        width={700}
      >
        <div style={{ marginBottom: '16px' }}>
          <label style={{ display: 'block', marginBottom: '8px', fontWeight: 'bold' }}>
            测试用例名称
          </label>
          <Input
            placeholder="例如: 登录页面测试、表单提交测试"
            value={exportTestCaseName}
            onChange={(e) => setExportTestCaseName(e.target.value)}
          />
        </div>
        <div>
          <label style={{ display: 'block', marginBottom: '8px', fontWeight: 'bold' }}>
            DSL JSON（可编辑）
          </label>
          <Input.TextArea
            value={exportDslJson}
            onChange={(e) => setExportDslJson(e.target.value)}
            rows={16}
            style={{ fontFamily: 'monospace', fontSize: '12px' }}
            placeholder="DSL JSON..."
          />
        </div>
      </Modal>
    </div>
  )
}

/**
 * 快照详细信息组件
 */
const SnapshotDetails: React.FC<{ snapshot: SnapshotWithDetails }> = ({ snapshot }) => {
  const [activeKey, setActiveKey] = useState<string[]>(snapshot.description ? ['analysis'] : ['elements'])
  const [detailData, setDetailData] = useState<SnapshotWithDetails>(snapshot)
  const [loadingDetail, setLoadingDetail] = useState(false)

  // 解析数据（兼容 [...] 和 { key: [...] } 两种结构）
  const unwrapData = (data: any, key: string) => {
    if (Array.isArray(data)) return data
    if (data && Array.isArray(data[key])) return data[key]
    return []
  }

  // 展开时从 API 加载完整数据（确保 elements/forms/links 有值）
  useEffect(() => {
    if (!snapshot.id) return

    const hasElements = unwrapData(snapshot.elements, 'elements').length > 0

    // 如果本地没有元素数据，从 API 获取完整详情
    if (!hasElements) {
      setLoadingDetail(true)
      pageApi.getDetail(snapshot.id)
        .then((res) => {
          const data = res.data
          setDetailData((prev) => ({
            ...prev,
            elements: unwrapData(data.elements, 'elements'),
            forms: unwrapData(data.forms, 'forms'),
            links: unwrapData(data.links, 'links'),
            description: data.description || prev.description,
          }))
        })
        .catch((err) => {
          console.error('加载快照详情失败:', err)
        })
        .finally(() => {
          setLoadingDetail(false)
        })
    } else {
      // 本地有数据，直接解包
      setDetailData((prev) => ({
        ...prev,
        elements: unwrapData(snapshot.elements, 'elements'),
        forms: unwrapData(snapshot.forms, 'forms'),
        links: unwrapData(snapshot.links, 'links'),
      }))
    }
  }, [snapshot.id])

  const elements = Array.isArray(detailData.elements) ? detailData.elements : []
  const forms = Array.isArray(detailData.forms) ? detailData.forms : []
  const links = Array.isArray(detailData.links) ? detailData.links : []

  const elementColumns = [
    {
      title: 'ID',
      dataIndex: 'id',
      key: 'id',
      width: 80,
      render: (text: string) => <Tag color="blue">{text}</Tag>,
    },
    {
      title: '标签',
      dataIndex: 'label',
      key: 'label',
      render: (text: string, record: any) => text || record.type,
    },
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
      width: 100,
      render: (text: string) => <Tag color="green">{text}</Tag>,
    },
    {
      title: '选择器',
      dataIndex: 'selector',
      key: 'selector',
      render: (text: string) => (
        <code style={{ background: '#f0f0f0', padding: '2px 4px', fontSize: '12px' }}>
          {text}
        </code>
      ),
    },
  ]

  const linkColumns = [
    {
      title: '链接文本',
      dataIndex: 'text',
      key: 'text',
      width: 150,
    },
    {
      title: 'href',
      dataIndex: 'href',
      key: 'href',
      render: (text: string) => (
        <span style={{ wordBreak: 'break-all', fontSize: '12px' }}>{text}</span>
      ),
    },
    {
      title: '选择器',
      dataIndex: 'selector',
      key: 'selector',
      width: 200,
      render: (text: string) => (
        <code style={{ background: '#f0f0f0', padding: '2px 4px', fontSize: '12px' }}>
          {text}
        </code>
      ),
    },
  ]

  const items = [
    ...(detailData.description ? [{
      key: 'analysis',
      label: '🤖 AI 智能分析',
      children: (
        <div className="analysis-content" style={{ padding: '8px 0' }}>
          <ReactMarkdown
            components={{
              p: ({ node, ...props }) => <p className="md-p" {...props} />,
              ul: ({ node, ...props }) => <ul className="md-ul" {...props} />,
              ol: ({ node, ...props }) => <ol className="md-ol" {...props} />,
              li: ({ node, ...props }) => <li className="md-li" {...props} />,
              code: ({ node, inline, ...props }) =>
                inline ? (
                  <code className="md-code-inline" {...props} />
                ) : (
                  <code className="md-code-block" {...props} />
                ),
              blockquote: ({ node, ...props }) => (
                <blockquote className="md-blockquote" {...props} />
              ),
            }}
          >
            {detailData.description}
          </ReactMarkdown>
        </div>
      ),
    }] : []),
    {
      key: 'elements',
      label: `📍 可交互元素 (${elements.length})`,
      children: (
        <Table
          columns={elementColumns}
          dataSource={elements}
          rowKey={(record: any) => record.id || Math.random().toString()}
          size="small"
          pagination={{ pageSize: 5 }}
          bordered
        />
      ),
    },
    {
      key: 'forms',
      label: `📝 表单 (${forms.length})`,
      children: (
        <div>
          {forms.length === 0 ? (
            <Empty description="未发现表单" image={Empty.PRESENTED_IMAGE_SIMPLE} />
          ) : (
            forms.map((form: any, idx: number) => (
              <Card key={idx} size="small" style={{ marginBottom: '12px', background: '#fafafa' }}>
                <div style={{ marginBottom: '8px' }}>
                  <strong>{form.name || `表单 ${idx + 1}`}</strong>
                  <div style={{ marginTop: '4px' }}>
                    <code style={{ background: '#fff', padding: '2px 4px', fontSize: '12px' }}>{form.selector}</code>
                  </div>
                </div>
                {form.fieldIds && form.fieldIds.length > 0 && (
                   <Tag>字段数: {form.fieldIds.length}</Tag>
                )}
              </Card>
            ))
          )}
        </div>
      ),
    },
    {
      key: 'links',
      label: `🔗 导航链接 (${links.length})`,
      children: (
        <Table
          columns={linkColumns}
          dataSource={links}
          rowKey={(record: any) => record.href + record.text || Math.random().toString()}
          size="small"
          pagination={{ pageSize: 5 }}
          bordered
        />
      ),
    },
  ]

  return (
    <div style={{ padding: '12px 0' }}>
      <div style={{ marginBottom: '12px', fontSize: '12px', color: '#666' }}>
        <strong>快照 ID:</strong>{' '}
        <code style={{ background: '#f0f0f0', padding: '2px 4px' }}>{snapshot.id}</code>
      </div>
      {loadingDetail ? (
        <Spin tip="加载详情数据..." style={{ display: 'block', padding: '20px 0' }} />
      ) : (
        <Collapse items={items} activeKey={activeKey} onChange={setActiveKey} />
      )}
    </div>
  )
}
