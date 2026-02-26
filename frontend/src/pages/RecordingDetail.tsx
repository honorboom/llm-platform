import React, { useEffect, useState } from 'react'
import {
  Card,
  Button,
  Space,
  Tag,
  Spin,
  message,
  Modal,
  Row,
  Col,
  Tabs,
  Descriptions,
  Timeline,
  Table,
  Statistic,
  Empty,
  Input,
  Steps,
  Checkbox,
} from 'antd'
import {
  ArrowLeftOutlined,
  DeleteOutlined,
  ThunderboltOutlined,
  PlayCircleOutlined,
  LinkOutlined,
  ClockCircleOutlined,
  PauseCircleOutlined,
} from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import { recordingApi, runApi, testCaseApi } from '../api/index.ts'
import { Recording, RecordingStatus, RecordingUserStep, HardenResult, Run, TestCase } from '../types/index.ts'

// 状态标签颜色映射
const statusColorMap: Record<RecordingStatus, string> = {
  [RecordingStatus.RECORDING]: 'processing',
  [RecordingStatus.STOPPED]: 'warning',
  [RecordingStatus.HARDENING]: 'processing',
  [RecordingStatus.HARDENED]: 'success',
  [RecordingStatus.FAILED]: 'error',
}

const statusLabelMap: Record<RecordingStatus, string> = {
  [RecordingStatus.RECORDING]: '录制中',
  [RecordingStatus.STOPPED]: '已停止',
  [RecordingStatus.HARDENING]: '加固中',
  [RecordingStatus.HARDENED]: '已加固',
  [RecordingStatus.FAILED]: '失败',
}

// 格式化时长
const formatDuration = (ms: number) => {
  if (ms < 1000) return `${ms}ms`
  const seconds = Math.floor(ms / 1000)
  const remainMs = ms % 1000
  if (seconds < 60) return `${seconds}s ${remainMs}ms`
  const minutes = Math.floor(seconds / 60)
  const remainSec = seconds % 60
  return `${minutes}m ${remainSec}s`
}

// 操作类型中文映射
const actionLabelMap: Record<string, string> = {
  click: '点击',
  input: '输入',
  navigate: '导航',
  scroll: '滚动',
  hover: '悬停',
  select: '选择',
  submit: '提交',
  wait: '等待',
  keypress: '按键',
  drag: '拖拽',
}

export const RecordingDetail: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [recording, setRecording] = useState<Recording | null>(null)
  const [loading, setLoading] = useState(false)
  const [userSteps, setUserSteps] = useState<RecordingUserStep[]>([])
  const [hardenResult, setHardenResult] = useState<HardenResult | null>(null)
  const [relatedRuns, setRelatedRuns] = useState<Run[]>([])
  const [testCaseDsl, setTestCaseDsl] = useState<string | null>(null)
  // 加固弹窗
  const [hardenModalVisible, setHardenModalVisible] = useState(false)
  const [hardenLoading, setHardenLoading] = useState(false)
  const [hardenGoal, setHardenGoal] = useState('')
  const [enableBoundaryTests, setEnableBoundaryTests] = useState(true)

  useEffect(() => {
    if (id) {
      loadRecordingDetail(id)
    }
  }, [id])

  const loadRecordingDetail = async (recordingId: string) => {
    setLoading(true)
    try {
      const res = await recordingApi.getById(recordingId)
      const data = res.data
      setRecording(data)

      // 从 manifest 接口加载用户步骤
      if (data.manifestRef && data.status !== RecordingStatus.RECORDING) {
        try {
          const manifestRes = await recordingApi.getManifest(recordingId)
          const manifest = manifestRes.data
          if (manifest && manifest.user_steps && Array.isArray(manifest.user_steps)) {
            const steps: RecordingUserStep[] = manifest.user_steps.map((s: any) => ({
              index: s.index,
              action: s.action,
              elementId: s.element_id,
              snapshotId: s.snapshot_id,
              url: s.url,
              valueMasked: s.value_masked,
              label: s.label,
              timestampMs: s.timestamp_ms,
              screenshotRef: s.screenshot_ref,
            }))
            setUserSteps(steps)
          }
        } catch {
          // manifest 加载失败时忽略，步骤区域会显示空状态
        }
      }

      // 如果有加固结果
      if (data.status === RecordingStatus.HARDENED && data.planIrRef) {
        setHardenResult({
          recordingId: data.id,
          status: data.status,
          planIrRef: data.planIrRef,
          planIrHash: data.planIrHash,
          testId: data.testId,
          compilerVersion: data.compilerVersion,
          promptVersion: data.promptVersion,
          hardenedAt: data.hardenedAt,
          hardenDurationMs: data.hardenDurationMs,
        })
      }

      // 加载关联的运行
      if (data.testId) {
        try {
          const runsRes = await runApi.getAll({ testcaseId: data.testId })
          setRelatedRuns(runsRes.data || [])
        } catch {
          // 忽略加载失败
        }
        // 加载测试用例 DSL 内容
        try {
          const tcRes = await testCaseApi.getById(data.testId)
          if (tcRes.data && tcRes.data.dslJson) {
            try {
              const formatted = JSON.stringify(JSON.parse(tcRes.data.dslJson), null, 2)
              setTestCaseDsl(formatted)
            } catch {
              setTestCaseDsl(tcRes.data.dslJson)
            }
          }
        } catch {
          // 忽略加载失败
        }
      }
    } catch (error) {
      message.error('加载录制详情失败')
    } finally {
      setLoading(false)
    }
  }

  // 停止录制
  const [stopLoading, setStopLoading] = useState(false)
  const handleStop = async () => {
    if (!recording) return
    Modal.confirm({
      title: '停止录制',
      content: '确定要停止录制吗？停止后浏览器将关闭，操作记录将被保存。',
      okText: '停止',
      cancelText: '取消',
      onOk: async () => {
        setStopLoading(true)
        try {
          await recordingApi.stop(recording.id)
          message.success('录制已停止')
          loadRecordingDetail(recording.id)
        } catch (error) {
          message.error('停止录制失败')
        } finally {
          setStopLoading(false)
        }
      },
    })
  }

  // 加固操作
  const handleHarden = async () => {
    if (!recording) return
    setHardenLoading(true)
    // 先关闭弹窗，提示正在执行
    setHardenModalVisible(false)
    setHardenGoal('')
    setEnableBoundaryTests(true)
    message.info('加固正在执行，请稍候...')
    // 立即更新前端状态为"加固中"
    setRecording({ ...recording, status: RecordingStatus.HARDENING })
    try {
      await recordingApi.harden(recording.id, {
        goalOverride: hardenGoal || undefined,
        enableBoundaryTests,
      })
      message.success('加固完成')
      // 重新加载详情
      loadRecordingDetail(recording.id)
    } catch (error: any) {
      const errMsg = error?.response?.data?.error || '加固失败'
      message.error(errMsg)
      // 重新加载详情以获取最新状态
      loadRecordingDetail(recording.id)
    } finally {
      setHardenLoading(false)
    }
  }

  // 删除操作
  const handleDelete = () => {
    if (!recording) return
    Modal.confirm({
      title: '确认删除',
      content: '确定要删除此录制吗？删除后不可恢复。',
      onOk: async () => {
        try {
          await recordingApi.delete(recording.id)
          message.success('删除成功')
          navigate('/recordings')
        } catch (error) {
          message.error('删除失败')
        }
      },
    })
  }

  // 执行回归
  const handleRunRegression = async () => {
    if (!recording || !recording.testId) return
    try {
      const res = await runApi.create({
        testcaseId: recording.testId,
        projectId: recording.projectId,
        triggeredBy: 'manual',
      })
      message.success('回归运行已创建')
      navigate(`/runs/${res.data.id}`)
    } catch (error) {
      message.error('创建回归运行失败')
    }
  }

  if (loading || !recording) {
    return <Spin style={{ display: 'flex', justifyContent: 'center', marginTop: '100px' }} />
  }

  // ========== 录制步骤 Tab ==========
  const renderStepsTab = () => {
    if (!userSteps || userSteps.length === 0) {
      return <Empty description="暂无录制步骤数据" />
    }

    return (
      <div style={{ maxHeight: '500px', overflowY: 'auto', paddingRight: '8px' }}>
        <Timeline
          items={userSteps.map((step) => ({
            color: step.action === 'navigate' ? 'blue' : 'green',
            children: (
              <div>
                <div style={{ marginBottom: '4px' }}>
                  <Tag color="blue">{actionLabelMap[step.action] || step.action}</Tag>
                  <span style={{ color: '#999', fontSize: '12px', marginLeft: '8px' }}>
                    <ClockCircleOutlined style={{ marginRight: '4px' }} />
                    {step.timestampMs}ms
                  </span>
                </div>
                {step.label && (
                  <div style={{ marginBottom: '2px' }}>
                    <strong>标签：</strong>{step.label}
                  </div>
                )}
                {step.url && (
                  <div style={{ marginBottom: '2px', color: '#1890ff' }}>
                    <LinkOutlined style={{ marginRight: '4px' }} />
                    {step.url}
                  </div>
                )}
                {step.elementId && (
                  <div style={{ fontSize: '12px', color: '#999' }}>
                    元素：{step.elementId}
                  </div>
                )}
                {step.valueMasked && (
                  <div style={{ fontSize: '12px', color: '#999' }}>
                    值：{step.valueMasked}
                  </div>
                )}
              </div>
            ),
          }))}
        />
      </div>
    )
  }

  // ========== 加固结果 Tab ==========
  const renderHardenTab = () => {
    if (recording.status !== RecordingStatus.HARDENED || !hardenResult) {
      return (
        <Empty description="尚未加固">
          {recording.status === RecordingStatus.STOPPED && (
            <Button type="primary" onClick={() => setHardenModalVisible(true)}>
              立即加固
            </Button>
          )}
        </Empty>
      )
    }

    return (
      <div>
        <Card style={{ marginBottom: '16px' }}>
          <Descriptions title="加固结果" column={2} bordered>
            <Descriptions.Item label="状态">
              <Tag color="success">已加固</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="Plan IR Ref">
              {hardenResult.planIrRef || '-'}
            </Descriptions.Item>
            <Descriptions.Item label="Plan IR Hash">
              {hardenResult.planIrHash || '-'}
            </Descriptions.Item>
            <Descriptions.Item label="关联测试 ID">
              {hardenResult.testId ? (
                <a onClick={() => navigate(`/test-assets/testcases/${hardenResult.testId}/edit`)}>
                  {hardenResult.testId}
                </a>
              ) : (
                '-'
              )}
            </Descriptions.Item>
            <Descriptions.Item label="编译器版本">
              {hardenResult.compilerVersion || '-'}
            </Descriptions.Item>
            <Descriptions.Item label="Prompt 版本">
              {hardenResult.promptVersion || '-'}
            </Descriptions.Item>
            <Descriptions.Item label="加固耗时">
              {hardenResult.hardenDurationMs
                ? formatDuration(hardenResult.hardenDurationMs)
                : '-'}
            </Descriptions.Item>
            <Descriptions.Item label="加固时间">
              {hardenResult.hardenedAt || '-'}
            </Descriptions.Item>
          </Descriptions>
        </Card>

        {hardenResult.testName && (
          <Card>
            <Statistic title="生成的测试用例" value={hardenResult.testName} />
          </Card>
        )}

        {testCaseDsl && (
          <Card title="测试用例 DSL" style={{ marginTop: '16px' }}>
            <div style={{ marginBottom: '8px' }}>
              <Button
                size="small"
                onClick={() => {
                  navigator.clipboard.writeText(testCaseDsl)
                  message.success('已复制到剪贴板')
                }}
              >
                复制 DSL
              </Button>
              {hardenResult.testId && (
                <Button
                  size="small"
                  type="link"
                  onClick={() => navigate(`/test-assets/testcases/${hardenResult.testId}/edit`)}
                >
                  编辑测试用例
                </Button>
              )}
            </div>
            <div
              style={{
                background: '#f5f5f5',
                padding: '12px',
                borderRadius: '4px',
                maxHeight: '500px',
                overflowY: 'auto',
                fontFamily: 'monospace',
                fontSize: '12px',
                lineHeight: '1.5',
                whiteSpace: 'pre-wrap',
                wordBreak: 'break-all',
              }}
            >
              {testCaseDsl}
            </div>
          </Card>
        )}
      </div>
    )
  }

  // ========== 回归运行 Tab ==========
  const renderRunsTab = () => {
    if (!recording.testId) {
      return <Empty description="录制尚未关联测试用例，请先进行加固" />
    }

    if (relatedRuns.length === 0) {
      return (
        <Empty description="暂无回归运行记录">
          <Button type="primary" icon={<PlayCircleOutlined />} onClick={handleRunRegression}>
            执行回归运行
          </Button>
        </Empty>
      )
    }

    const runColumns = [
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
        title: '状态',
        dataIndex: 'status',
        key: 'status',
        render: (status: string) => {
          const colorMap: Record<string, string> = {
            QUEUED: 'default',
            RUNNING: 'processing',
            DONE: 'success',
            ERROR: 'error',
          }
          return <Tag color={colorMap[status] || 'default'}>{status}</Tag>
        },
      },
      {
        title: '结果',
        dataIndex: 'result',
        key: 'result',
        render: (result: string | undefined) => {
          if (!result) return '-'
          return (
            <Tag color={result === 'PASS' ? 'green' : 'red'}>
              {result === 'PASS' ? '通过' : '失败'}
            </Tag>
          )
        },
      },
      {
        title: '耗时',
        dataIndex: 'durationMs',
        key: 'durationMs',
        render: (ms: number | undefined) => (ms ? formatDuration(ms) : '-'),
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
    ]

    return (
      <div>
        <div style={{ marginBottom: '16px' }}>
          <Button type="primary" icon={<PlayCircleOutlined />} onClick={handleRunRegression}>
            执行回归运行
          </Button>
        </div>
        <Table
          columns={runColumns}
          dataSource={relatedRuns}
          rowKey="id"
          pagination={{ pageSize: 10 }}
        />
      </div>
    )
  }

  // ========== 链路关系 Tab ==========
  const renderTraceabilityTab = () => {
    const steps = [
      {
        title: '录制',
        description: recording.name,
        status: 'finish' as const,
      },
      {
        title: '快照',
        description: recording.snapshotIds && recording.snapshotIds.length > 0
          ? `${recording.snapshotIds.length} 个快照`
          : '无快照',
        status: (recording.snapshotIds && recording.snapshotIds.length > 0 ? 'finish' : 'wait') as 'finish' | 'wait',
      },
      {
        title: 'Plan IR',
        description: recording.planIrRef || '未生成',
        status: (recording.planIrRef ? 'finish' : 'wait') as 'finish' | 'wait',
      },
      {
        title: '测试用例',
        description: recording.testId || '未关联',
        status: (recording.testId ? 'finish' : 'wait') as 'finish' | 'wait',
      },
      {
        title: '回归运行',
        description: relatedRuns.length > 0 ? `${relatedRuns.length} 次运行` : '无运行',
        status: (relatedRuns.length > 0 ? 'finish' : 'wait') as 'finish' | 'wait',
      },
    ]

    return (
      <div>
        <Card title="录制到测试的全链路" style={{ marginBottom: '16px' }}>
          <Steps items={steps} />
        </Card>

        <Row gutter={16}>
          <Col xs={24} md={12}>
            <Card title="录制信息" size="small">
              <Descriptions column={1} size="small">
                <Descriptions.Item label="录制 ID">{recording.id}</Descriptions.Item>
                <Descriptions.Item label="项目 ID">{recording.projectId}</Descriptions.Item>
                <Descriptions.Item label="目标 URL">{recording.targetUrl}</Descriptions.Item>
                <Descriptions.Item label="Trace Ref">{recording.traceRef || '-'}</Descriptions.Item>
                <Descriptions.Item label="HAR Ref">{recording.harRef || '-'}</Descriptions.Item>
              </Descriptions>
            </Card>
          </Col>
          <Col xs={24} md={12}>
            <Card title="快照与产出" size="small">
              <Descriptions column={1} size="small">
                <Descriptions.Item label="快照 IDs">
                  {recording.snapshotIds && recording.snapshotIds.length > 0
                    ? recording.snapshotIds.join(', ')
                    : '-'}
                </Descriptions.Item>
                <Descriptions.Item label="Plan IR Ref">{recording.planIrRef || '-'}</Descriptions.Item>
                <Descriptions.Item label="Plan IR Hash">{recording.planIrHash || '-'}</Descriptions.Item>
                <Descriptions.Item label="测试用例 ID">
                  {recording.testId ? (
                    <a onClick={() => navigate(`/test-assets/testcases/${recording.testId}/edit`)}>
                      {recording.testId}
                    </a>
                  ) : (
                    '-'
                  )}
                </Descriptions.Item>
                <Descriptions.Item label="Manifest Ref">{recording.manifestRef || '-'}</Descriptions.Item>
              </Descriptions>
            </Card>
          </Col>
        </Row>
      </div>
    )
  }

  return (
    <Spin spinning={loading}>
      {/* 返回按钮 */}
      <Button
        icon={<ArrowLeftOutlined />}
        onClick={() => navigate('/recordings')}
        style={{ marginBottom: '16px' }}
      >
        返回录制列表
      </Button>

      {/* 基本信息卡片 */}
      <Card
        title={recording.name}
        extra={
          <Space>
            <Tag color={statusColorMap[recording.status]}>
              {statusLabelMap[recording.status] || recording.status}
            </Tag>
            {recording.status === RecordingStatus.RECORDING && (
              <Button
                type="primary"
                danger
                icon={<PauseCircleOutlined />}
                loading={stopLoading}
                onClick={handleStop}
              >
                停止录制
              </Button>
            )}
            {recording.status === RecordingStatus.STOPPED && (
              <Button
                type="primary"
                icon={<ThunderboltOutlined />}
                onClick={() => {
                  setHardenGoal(recording.goal || '')
                  setHardenModalVisible(true)
                }}
              >
                加固
              </Button>
            )}
            {recording.status === RecordingStatus.HARDENED && recording.testId && (
              <Button
                type="primary"
                icon={<PlayCircleOutlined />}
                onClick={handleRunRegression}
              >
                执行回归
              </Button>
            )}
            <Button danger icon={<DeleteOutlined />} onClick={handleDelete}>
              删除
            </Button>
          </Space>
        }
        style={{ marginBottom: '16px' }}
      >
        <Row gutter={16}>
          <Col xs={24} sm={12} md={4}>
            <Statistic title="状态" value={statusLabelMap[recording.status] || recording.status} />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Statistic title="目标 URL" value={recording.targetUrl} valueStyle={{ fontSize: '14px' }} />
          </Col>
          <Col xs={24} sm={12} md={4}>
            <Statistic title="步骤数" value={recording.stepCount || 0} />
          </Col>
          <Col xs={24} sm={12} md={4}>
            <Statistic
              title="时长"
              value={recording.durationMs ? formatDuration(recording.durationMs) : '-'}
            />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Statistic title="创建时间" value={recording.createdAt} valueStyle={{ fontSize: '14px' }} />
          </Col>
        </Row>
        {recording.goal && (
          <div style={{ marginTop: '16px' }}>
            <strong>目标：</strong>{recording.goal}
          </div>
        )}
        {recording.errorMessage && (
          <div style={{ marginTop: '16px', color: '#ff4d4f' }}>
            <strong>错误信息：</strong>{recording.errorMessage}
          </div>
        )}
      </Card>

      {/* Tabs */}
      <Card>
        <Tabs
          items={[
            { key: 'steps', label: '录制步骤', children: renderStepsTab() },
            { key: 'harden', label: '加固结果', children: renderHardenTab() },
            { key: 'runs', label: '回归运行', children: renderRunsTab() },
            { key: 'traceability', label: '链路关系', children: renderTraceabilityTab() },
          ]}
        />
      </Card>

      {/* 加固弹窗 */}
      <Modal
        title="AI 加固"
        open={hardenModalVisible}
        onOk={handleHarden}
        onCancel={() => {
          setHardenModalVisible(false)
          setHardenGoal('')
          setEnableBoundaryTests(true)
        }}
        confirmLoading={hardenLoading}
        okText="开始加固"
        cancelText="取消"
      >
        <Descriptions column={1} style={{ marginBottom: '16px' }}>
          <Descriptions.Item label="录制名称">{recording.name}</Descriptions.Item>
          <Descriptions.Item label="目标 URL">{recording.targetUrl}</Descriptions.Item>
          <Descriptions.Item label="步骤数">{recording.stepCount}</Descriptions.Item>
        </Descriptions>
        <div>
          <label style={{ display: 'block', marginBottom: '8px', fontWeight: 500 }}>
            测试目标（Goal）
          </label>
          <Input.TextArea
            value={hardenGoal}
            onChange={(e) => setHardenGoal(e.target.value)}
            placeholder="描述测试目标，AI 将据此生成加固的测试用例"
            rows={3}
          />
        </div>
        <div style={{ marginTop: '16px' }}>
          <Checkbox
            checked={enableBoundaryTests}
            onChange={(e) => setEnableBoundaryTests(e.target.checked)}
          >
            生成边界测试变体（空值、特殊字符、无效格式、XSS、SQL注入等）
          </Checkbox>
        </div>
      </Modal>
    </Spin>
  )
}
