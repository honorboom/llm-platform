import React, { useEffect, useState } from 'react'
import {
  Card,
  Table,
  Button,
  Space,
  Tag,
  Spin,
  message,
  Tabs,
  Statistic,
  Row,
  Col,
  Modal,
  Progress,
  Tooltip,
  Input,
  Select,
  DatePicker,
  Segmented,
  Empty,
  Alert,
} from 'antd'
import {
  PlayCircleOutlined,
  DeleteOutlined,
  DownloadOutlined,
  EyeOutlined,
  ReloadOutlined,
} from '@ant-design/icons'
import dayjs from 'dayjs'
import { useNavigate, useParams } from 'react-router-dom'
import { runApi, stepResultApi, artifactApi, systemApi, testCaseApi } from '../api'
import { Run, RunStatus, RunResult, StepResult, Artifact, RunSummary, NetworkRequest, TestCase } from '../types'
import { StepTimeline } from '../components/StepTimeline'
import { StepProgressOverview } from '../components/StepProgressOverview'
import { ExecutionReportTab } from '../components/ExecutionReportTab'

// ==================== Runs 列表页 ====================
export const RunsList: React.FC = () => {
  const navigate = useNavigate()
  const [activeTab, setActiveTab] = useState('runs')
  const [runs, setRuns] = useState<Run[]>([])
  const [loading, setLoading] = useState(false)
  const [testCases, setTestCases] = useState<TestCase[]>([])
  const [testCasesLoading, setTestCasesLoading] = useState(false)
  const [selectedTestCase, setSelectedTestCase] = useState<TestCase | null>(null)
  const [executingTestCase, setExecutingTestCase] = useState(false)
  const [filter, setFilter] = useState({
    status: '',
    result: '',
    triggeredBy: '',
    projectId: '',
    dateRange: [],
  })

  // 加载运行列表
  const loadRuns = async () => {
    setLoading(true)
    try {
      const params: any = {}
      if (filter.status) params.status = filter.status
      if (filter.result) params.result = filter.result
      if (filter.triggeredBy) params.triggeredBy = filter.triggeredBy
      if (filter.projectId) params.projectId = filter.projectId

      const res = await runApi.getAll(params)
      setRuns(res.data)
    } catch (error) {
      message.error('加载运行列表失败')
    } finally {
      setLoading(false)
    }
  }

  // 加载测试用例列表
  const loadTestCases = async () => {
    setTestCasesLoading(true)
    try {
      const res = await testCaseApi.getAll()
      setTestCases(res.data)
    } catch (error) {
      message.error('加载测试用例列表失败')
    } finally {
      setTestCasesLoading(false)
    }
  }

  // 执行选定的测试用例
  const handleExecuteTestCase = async (testCase: TestCase) => {
    Modal.confirm({
      title: '执行测试用例',
      content: `确定要执行测试用例"${testCase.name}"吗?`,
      okText: '执行',
      cancelText: '取消',
      onOk: async () => {
        setExecutingTestCase(true)
        try {
          const res = await runApi.create({
            testcaseId: testCase.id,
            projectId: testCase.projectId,
          })
          message.success(`用例已执行，Run ID: ${res.data.id}`)
          setSelectedTestCase(null)
          loadRuns()
          // 导航到运行详情页面
          setTimeout(() => {
            navigate(`/runs/${res.data.id}`)
          }, 500)
        } catch (error) {
          message.error('执行用例失败')
        } finally {
          setExecutingTestCase(false)
        }
      },
    })
  }

  useEffect(() => {
    loadRuns()
  }, [filter])

  // 当标签页切换时加载测试用例
  useEffect(() => {
    if (activeTab === 'testcases') {
      loadTestCases()
    }
  }, [activeTab])

  // 删除运行
  const handleDeleteRun = (runId: string) => {
    Modal.confirm({
      title: '确认删除',
      content: '确定要删除此运行吗？',
      onOk: async () => {
        try {
          await runApi.delete(runId)
          message.success('删除成功')
          loadRuns()
        } catch (error) {
          message.error('删除失败')
        }
      },
    })
  }

  const columns = [
    {
      title: 'Run ID',
      dataIndex: 'id',
      key: 'id',
      width: 120,
      render: (text: string) => (
        <a onClick={() => navigate(`/runs/${text}`)}>{text.slice(0, 8)}</a>
      ),
    },
    {
      title: '项目',
      dataIndex: 'projectId',
      key: 'projectId',
      render: (text: string) => text ? text.slice(0, 12) : '-',
    },
    {
      title: '用例',
      dataIndex: 'testcaseId',
      key: 'testcaseId',
      render: (text: string) => text ? text.slice(0, 12) : '-',
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      render: (status: RunStatus) => {
        const colorMap = {
          [RunStatus.QUEUED]: 'default',
          [RunStatus.RUNNING]: 'processing',
          [RunStatus.DONE]: 'success',
          [RunStatus.ERROR]: 'error',
        }
        return <Tag color={colorMap[status]}>{status}</Tag>
      },
    },
    {
      title: '结果',
      dataIndex: 'result',
      key: 'result',
      render: (result: RunResult | undefined) => {
        if (!result) return '-'
        return (
          <Tag color={result === RunResult.PASS ? 'green' : 'red'}>
            {result === RunResult.PASS ? '通过' : '失败'}
          </Tag>
        )
      },
    },
    {
      title: '耗时',
      dataIndex: 'durationMs',
      key: 'durationMs',
      render: (duration: number | undefined) => {
        if (!duration) return '-'
        const seconds = Math.floor(duration / 1000)
        const ms = duration % 1000
        return `${seconds}s ${ms}ms`
      },
    },
    {
      title: '触发来源',
      dataIndex: 'triggeredBy',
      key: 'triggeredBy',
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      key: 'createdAt',
    },
    {
      title: '操作',
      key: 'action',
      width: 120,
      render: (_: any, record: Run) => (
        <Space size="small">
          <Button
            type="link"
            size="small"
            icon={<EyeOutlined />}
            onClick={() => navigate(`/runs/${record.id}`)}
          />
          <Button
            type="link"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={() => handleDeleteRun(record.id)}
          />
        </Space>
      ),
    },
  ]

  return (
    <div>
      <h1>运行中心</h1>

      <Tabs activeKey={activeTab} onChange={setActiveTab}>
        {/* 运行列表标签页 */}
        <Tabs.TabPane tab="运行记录" key="runs">
          <Card style={{ marginBottom: '16px' }}>
            <Row gutter={16}>
              <Col xs={24} sm={12} md={6}>
                <Select
                  placeholder="状态"
                  allowClear
                  value={filter.status || undefined}
                  onChange={(value) => setFilter({ ...filter, status: value })}
                  options={[
                    { label: 'Queued', value: 'QUEUED' },
                    { label: 'Running', value: 'RUNNING' },
                    { label: 'Done', value: 'DONE' },
                    { label: 'Error', value: 'ERROR' },
                  ]}
                  style={{ width: '100%' }}
                />
              </Col>
              <Col xs={24} sm={12} md={6}>
                <Select
                  placeholder="结果"
                  allowClear
                  value={filter.result || undefined}
                  onChange={(value) => setFilter({ ...filter, result: value })}
                  options={[
                    { label: 'Pass', value: 'PASS' },
                    { label: 'Fail', value: 'FAIL' },
                  ]}
                  style={{ width: '100%' }}
                />
              </Col>
              <Col xs={24} sm={12} md={6}>
                <Select
                  placeholder="触发来源"
                  allowClear
                  value={filter.triggeredBy || undefined}
                  onChange={(value) => setFilter({ ...filter, triggeredBy: value })}
                  options={[
                    { label: 'Manual', value: 'manual' },
                    { label: 'Chat', value: 'chat' },
                    { label: 'CI', value: 'ci' },
                    { label: 'API', value: 'api' },
                  ]}
                  style={{ width: '100%' }}
                />
              </Col>
              <Col xs={24} sm={12} md={6}>
                <Button block onClick={loadRuns} icon={<ReloadOutlined />}>
                  刷新
                </Button>
              </Col>
            </Row>
          </Card>

          <Card>
            <Table columns={columns} dataSource={runs} rowKey="id" loading={loading} pagination={{ pageSize: 20 }} />
          </Card>
        </Tabs.TabPane>

        {/* 测试用例执行标签页 */}
        <Tabs.TabPane tab="执行测试用例" key="testcases">
          <Card style={{ marginBottom: '16px' }}>
            <Alert
              message="在此页面可以选择已保存的测试用例直接执行"
              type="info"
              showIcon
              style={{ marginBottom: '16px' }}
            />
          </Card>

          {selectedTestCase ? (
            // 显示选定的测试用例详情和执行选项
            <Card
              title={`执行测试用例: ${selectedTestCase.name}`}
              extra={
                <Button type="text" onClick={() => setSelectedTestCase(null)}>
                  ← 返回
                </Button>
              }
            >
              <Row gutter={16} style={{ marginBottom: '24px' }}>
                <Col xs={24} sm={12} md={6}>
                  <Statistic title="项目 ID" value={selectedTestCase.projectId} valueStyle={{ fontSize: '14px' }} />
                </Col>
                <Col xs={24} sm={12} md={6}>
                  <Statistic title="版本" value={selectedTestCase.version} />
                </Col>
                <Col xs={24} sm={12} md={6}>
                  <Statistic
                    title="最后运行状态"
                    value={selectedTestCase.lastRunStatus ? (selectedTestCase.lastRunStatus === 'PASS' ? '通过' : '失败') : '未运行'}
                    valueStyle={{ fontSize: '14px', color: selectedTestCase.lastRunStatus === 'PASS' ? '#52c41a' : '#ff4d4f' }}
                  />
                </Col>
              </Row>

              <div style={{ marginBottom: '24px' }}>
                <h3>测试用例描述</h3>
                <p>{selectedTestCase.description || '暂无描述'}</p>
              </div>

              {selectedTestCase.tags && selectedTestCase.tags.length > 0 && (
                <div style={{ marginBottom: '24px' }}>
                  <h3>标签</h3>
                  <Space>
                    {selectedTestCase.tags.map((tag) => (
                      <Tag key={tag}>{tag}</Tag>
                    ))}
                  </Space>
                </div>
              )}

              <div style={{ marginBottom: '24px' }}>
                <h3>DSL 内容</h3>
                <div
                  style={{
                    background: '#f5f5f5',
                    padding: '12px',
                    borderRadius: '4px',
                    maxHeight: '300px',
                    overflow: 'auto',
                    fontFamily: 'monospace',
                    fontSize: '12px',
                  }}
                >
                  <pre>{selectedTestCase.dslJson}</pre>
                </div>
              </div>

              <Space>
                <Button
                  type="primary"
                  icon={<PlayCircleOutlined />}
                  loading={executingTestCase}
                  onClick={() => handleExecuteTestCase(selectedTestCase)}
                  size="large"
                >
                  立即执行
                </Button>
                <Button onClick={() => setSelectedTestCase(null)}>取消</Button>
              </Space>
            </Card>
          ) : (
            // 显示测试用例列表
            <Card>
              {testCasesLoading ? (
                <Spin />
              ) : testCases.length === 0 ? (
                <Empty description="暂无测试用例" />
              ) : (
                <Table
                  columns={[
                    {
                      title: '用例名称',
                      dataIndex: 'name',
                      key: 'name',
                    },
                    {
                      title: '项目',
                      dataIndex: 'projectId',
                      key: 'projectId',
                    },
                    {
                      title: '标签',
                      dataIndex: 'tags',
                      key: 'tags',
                      render: (tags: string[]) => (
                        <>
                          {tags?.map((tag) => (
                            <Tag key={tag}>{tag}</Tag>
                          ))}
                        </>
                      ),
                    },
                    {
                      title: '版本',
                      dataIndex: 'version',
                      key: 'version',
                    },
                    {
                      title: '最后运行状态',
                      dataIndex: 'lastRunStatus',
                      key: 'lastRunStatus',
                      render: (status: string | undefined) => {
                        if (!status) return '未运行'
                        return (
                          <Tag color={status === 'PASS' ? 'green' : 'red'}>
                            {status === 'PASS' ? '通过' : '失败'}
                          </Tag>
                        )
                      },
                    },
                    {
                      title: '更新时间',
                      dataIndex: 'updatedAt',
                      key: 'updatedAt',
                    },
                    {
                      title: '操作',
                      key: 'action',
                      render: (_: any, record: TestCase) => (
                        <Space size="small">
                          <Button
                            type="link"
                            size="small"
                            icon={<EyeOutlined />}
                            onClick={() => setSelectedTestCase(record)}
                            title="查看详情和执行"
                          >
                            执行
                          </Button>
                        </Space>
                      ),
                    },
                  ]}
                  dataSource={testCases}
                  rowKey="id"
                  pagination={{ pageSize: 20 }}
                />
              )}
            </Card>
          )}
        </Tabs.TabPane>
      </Tabs>
    </div>
  )
}

// ==================== Runs 详情页 ====================
export const RunDetail: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [run, setRun] = useState<Run | null>(null)
  const [summary, setSummary] = useState<RunSummary | null>(null)
  const [steps, setSteps] = useState<StepResult[]>([])
  const [networkRequests, setNetworkRequests] = useState<NetworkRequest[]>([])
  const [artifacts, setArtifacts] = useState<Artifact[]>([])
  const [loading, setLoading] = useState(false)
  const [stepFilter, setStepFilter] = useState<'all' | 'failed'>('all')
  const [stepViewMode, setStepViewMode] = useState<'timeline' | 'table'>('timeline')
  const [networkFilter, setNetworkFilter] = useState<'all' | '4xx' | '5xx'>('all')

  useEffect(() => {
    if (id) {
      loadRunDetail(id)
    }
  }, [id])

  const loadRunDetail = async (runId: string) => {
    setLoading(true)
    try {
      const [runRes, summaryRes, stepsRes, networkRes, artifactsRes] = await Promise.all([
        runApi.getById(runId),
        runApi.getSummary(runId),
        runApi.getSteps(runId),
        runApi.getNetworkRequests(runId),
        runApi.getArtifacts(runId),
      ])

      setRun(runRes.data)
      setSummary(summaryRes.data)
      setSteps(stepsRes.data)
      setNetworkRequests(networkRes.data)
      setArtifacts(artifactsRes.data)
    } catch (error) {
      message.error('加载运行详情失败')
    } finally {
      setLoading(false)
    }
  }

  if (!run) {
    return <Spin />
  }

  // ========== Summary Tab ==========
  const renderSummaryTab = () => {
    if (!summary) return <Spin />

    return (
      <div>
        {/* 步骤进度总览 */}
        {steps.length > 0 && (
          <StepProgressOverview steps={steps} summary={summary} run={run} />
        )}

        {/* 结果卡片 */}
        <Row gutter={16} style={{ marginBottom: '24px' }}>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="结果"
                value={run.result === RunResult.PASS ? '通过' : '失败'}
                valueStyle={{
                  color: run.result === RunResult.PASS ? '#52c41a' : '#ff4d4f',
                  fontSize: '24px',
                }}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="通过步骤"
                value={`${summary.pass_count} / ${summary.total_steps}`}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="通过断言"
                value={`${summary.assertions_passed} / ${summary.total_assertions}`}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="耗时"
                value={`${Math.floor(summary.duration_ms / 1000)}s`}
              />
            </Card>
          </Col>
        </Row>

        {/* 失败信息 */}
        {run.result === RunResult.FAIL && summary.error_message && (
          <Card style={{ marginBottom: '24px', background: '#fff2e8' }}>
            <h3>失败原因</h3>
            <p>步骤: {summary.first_failure_step_id}</p>
            <p style={{ color: '#ff4d4f' }}>{summary.error_message}</p>
          </Card>
        )}

        {/* 预算使用情况 */}
        <Card style={{ marginBottom: '24px' }}>
          <h3>预算使用情况</h3>
          <Row gutter={16}>
            <Col xs={24} sm={12} md={6}>
              <div style={{ marginBottom: '12px' }}>
                <p>步骤: {summary.budgets_used.steps_used} / {summary.budgets_used.max_steps}</p>
                <Progress
                  percent={Math.min(
                    100,
                    (summary.budgets_used.steps_used / summary.budgets_used.max_steps) * 100
                  )}
                />
              </div>
            </Col>
            <Col xs={24} sm={12} md={6}>
              <div style={{ marginBottom: '12px' }}>
                <p>时间: {summary.budgets_used.time_used_sec}s / {summary.budgets_used.max_time_sec}s</p>
                <Progress
                  percent={Math.min(
                    100,
                    (summary.budgets_used.time_used_sec / summary.budgets_used.max_time_sec) * 100
                  )}
                />
              </div>
            </Col>
            <Col xs={24} sm={12} md={6}>
              <div style={{ marginBottom: '12px' }}>
                <p>API: {summary.budgets_used.api_calls_used} / {summary.budgets_used.max_api_calls}</p>
                <Progress
                  percent={Math.min(
                    100,
                    (summary.budgets_used.api_calls_used / summary.budgets_used.max_api_calls) * 100
                  )}
                />
              </div>
            </Col>
          </Row>
        </Card>

        {/* 工件摘要 */}
        <Card>
          <h3>工件摘要</h3>
          <Space direction="vertical" style={{ width: '100%' }}>
            <p>📷 {artifacts.filter((a) => a.type === 'SCREENSHOT').length} 个截图</p>
            {artifacts.find((a) => a.type === 'TRACE') && <p>📦 Trace 已保存</p>}
            {artifacts.find((a) => a.type === 'API_DUMP') && <p>📋 API Dump</p>}
            {artifacts.find((a) => a.type === 'LOG') && <p>📝 日志</p>}
          </Space>
        </Card>
      </div>
    )
  }

  // ========== Steps Tab ==========
  const stepsColumns = [
    {
      title: '#',
      dataIndex: 'stepIndex',
      key: 'stepIndex',
      width: 50,
    },
    {
      title: 'Step ID',
      dataIndex: 'stepId',
      key: 'stepId',
    },
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      render: (status: string) => (
        <Tag color={status === 'PASS' ? 'green' : status === 'FAIL' ? 'red' : 'default'}>
          {status}
        </Tag>
      ),
    },
    {
      title: '耗时 (ms)',
      dataIndex: 'actualDurationMs',
      key: 'actualDurationMs',
    },
    {
      title: '断言',
      dataIndex: 'assertionsPassed',
      key: 'assertionsPassed',
      render: (passed: number, record: StepResult) => `${passed} / ${record.totalAssertions}`,
    },
    {
      title: '描述',
      dataIndex: 'description',
      key: 'description',
    },
  ]

  const renderStepsTab = () => {
    const filteredSteps =
      stepFilter === 'failed'
        ? steps.filter((s) => s.status === 'FAIL')
        : steps

    return (
      <div>
        <div style={{ marginBottom: '16px', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <Segmented
            value={stepFilter}
            onChange={(value) => setStepFilter(value as any)}
            options={[
              { label: '全部', value: 'all' },
              { label: '仅失败', value: 'failed' },
            ]}
          />
          <Segmented
            value={stepViewMode}
            onChange={(value) => setStepViewMode(value as any)}
            options={[
              { label: '时间轴', value: 'timeline' },
              { label: '表格', value: 'table' },
            ]}
          />
        </div>

        <div style={{ maxHeight: '600px', overflowY: 'auto', paddingRight: '8px' }}>
          {stepViewMode === 'timeline' ? (
            <StepTimeline
              steps={filteredSteps}
              isRunning={run.status === RunStatus.RUNNING}
            />
          ) : (
            <Table
              columns={stepsColumns}
              dataSource={filteredSteps}
              rowKey="id"
              expandable={{
                expandedRowRender: (record: StepResult) => (
                  <div>
                    <p>
                      <strong>错误信息:</strong> {record.error || '无'}
                    </p>
                    <p>
                      <strong>输入:</strong> {JSON.stringify(record.input, null, 2)}
                    </p>
                    <p>
                      <strong>输出:</strong> {JSON.stringify(record.output, null, 2)}
                    </p>
                  </div>
                ),
              }}
              pagination={false}
            />
          )}
        </div>
      </div>
    )
  }

  // ========== Network Tab ==========
  const networkColumns = [
    {
      title: '方法',
      dataIndex: 'method',
      key: 'method',
      width: 80,
    },
    {
      title: 'URL',
      dataIndex: 'url',
      key: 'url',
      render: (url: string) => url ? <Tooltip title={url}>{url.slice(0, 50)}...</Tooltip> : '-',
    },
    {
      title: '状态码',
      dataIndex: 'statusCode',
      key: 'statusCode',
      render: (code: number) => {
        if (!code) return '-'
        let color = 'green'
        if (code >= 400 && code < 500) color = 'orange'
        if (code >= 500) color = 'red'
        return <Tag color={color}>{code}</Tag>
      },
    },
    {
      title: '耗时 (ms)',
      dataIndex: 'responseTimeMs',
      key: 'responseTimeMs',
    },
    {
      title: '断言',
      dataIndex: 'assertionPassed',
      key: 'assertionPassed',
      render: (passed: boolean | undefined) => {
        if (passed === undefined) return '-'
        return <Tag color={passed ? 'green' : 'red'}>{passed ? '通过' : '失败'}</Tag>
      },
    },
  ]

  const filteredNetworkRequests =
    networkFilter === 'all'
      ? networkRequests
      : networkFilter === '4xx'
        ? networkRequests.filter((r: any) => r.statusCode >= 400 && r.statusCode < 500)
        : networkRequests.filter((r: any) => r.statusCode >= 500)

  const renderNetworkTab = () => {
    return (
      <div>
        <div style={{ marginBottom: '16px' }}>
          <Segmented
            value={networkFilter}
            onChange={(value) => setNetworkFilter(value as any)}
            options={[
              { label: '全部', value: 'all' },
              { label: '4xx', value: '4xx' },
              { label: '5xx', value: '5xx' },
            ]}
          />
        </div>
        <Table
          columns={networkColumns}
          dataSource={filteredNetworkRequests}
          rowKey="id"
          expandable={{
            expandedRowRender: (record: NetworkRequest) => (
              <div>
                <h4>请求头</h4>
                <pre>{JSON.stringify(record.requestHeaders, null, 2)}</pre>
                <h4>响应体 (已脱敏)</h4>
                <pre>{record.responseBody?.slice(0, 500)}...</pre>
              </div>
            ),
          }}
          pagination={false}
        />
      </div>
    )
  }

  // ========== Artifacts Tab ==========
  const artifactColumns = [
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
    },
    {
      title: '文件名',
      dataIndex: 'fileName',
      key: 'fileName',
    },
    {
      title: '大小',
      dataIndex: 'fileSize',
      key: 'fileSize',
      render: (size: number) => {
        if (size < 1024) return `${size} B`
        if (size < 1024 * 1024) return `${(size / 1024).toFixed(2)} KB`
        return `${(size / (1024 * 1024)).toFixed(2)} MB`
      },
    },
    {
      title: '操作',
      key: 'action',
      render: (_: any, record: Artifact) => (
        <Space>
          <Button
            type="link"
            size="small"
            icon={<EyeOutlined />}
            onClick={() => {
              if (record.type === 'SCREENSHOT') {
                Modal.info({
                  title: '截图预览',
                  content: <img src={record.filePath} style={{ maxWidth: '100%' }} />,
                })
              }
            }}
          />
          <Button type="link" size="small" icon={<DownloadOutlined />} />
        </Space>
      ),
    },
  ]

  const renderArtifactsTab = () => {
    return (
      <Table
        columns={artifactColumns}
        dataSource={artifacts}
        rowKey="id"
        pagination={false}
      />
    )
  }

  // ========== Re-run Tab ==========
  const renderRerunTab = () => {
    return (
      <div>
        <Card style={{ marginBottom: '16px' }}>
          <h3>重新运行</h3>
          <p>使用同一个 DSL 重新运行此用例</p>
          <Button type="primary" icon={<PlayCircleOutlined />} onClick={() => message.info('功能开发中')}>
            立即运行
          </Button>
        </Card>
      </div>
    )
  }

  return (
    <Spin spinning={loading}>
      <Button onClick={() => navigate('/runs')} style={{ marginBottom: '16px' }}>
        ← 返回运行列表
      </Button>

      <Card
        title={`Run #${run.id.slice(0, 8)}`}
        extra={
          <Space>
            <Tag color={run.status === RunStatus.DONE ? 'success' : 'processing'}>
              {run.status}
            </Tag>
            {run.result && (
              <Tag color={run.result === RunResult.PASS ? 'green' : 'red'}>
                {run.result}
              </Tag>
            )}
          </Space>
        }
      >
        <Tabs
          items={[
            { key: 'summary', label: '摘要', children: renderSummaryTab() },
            { key: 'steps', label: '步骤', children: renderStepsTab() },
            { key: 'network', label: '网络', children: renderNetworkTab() },
            { key: 'artifacts', label: '工件', children: renderArtifactsTab() },
            {
              key: 'report',
              label: '测试报告',
              children: (
                <ExecutionReportTab
                  run={run}
                  summary={summary}
                  steps={steps}
                  networkRequests={networkRequests}
                />
              ),
            },
            { key: 'rerun', label: '重新运行', children: renderRerunTab() },
          ]}
        />
      </Card>
    </Spin>
  )
}
