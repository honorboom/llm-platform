import React, { useEffect, useState } from 'react'
import {
  Card,
  Table,
  Button,
  Space,
  Tag,
  message,
  Modal,
  Row,
  Col,
  Select,
  Input,
  Form,
  Descriptions,
} from 'antd'
import {
  PlusOutlined,
  DeleteOutlined,
  EyeOutlined,
  ReloadOutlined,
  ThunderboltOutlined,
  PauseCircleOutlined,
} from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import { recordingApi, projectApi } from '../api/index.ts'
import { Recording, RecordingStatus, Project } from '../types/index.ts'

// 状态标签颜色映射
const statusColorMap: Record<RecordingStatus, string> = {
  [RecordingStatus.RECORDING]: 'processing',
  [RecordingStatus.STOPPED]: 'warning',
  [RecordingStatus.HARDENING]: 'processing',
  [RecordingStatus.HARDENED]: 'success',
  [RecordingStatus.FAILED]: 'error',
}

// 状态中文映射
const statusLabelMap: Record<RecordingStatus, string> = {
  [RecordingStatus.RECORDING]: '录制中',
  [RecordingStatus.STOPPED]: '已停止',
  [RecordingStatus.HARDENING]: '加固中',
  [RecordingStatus.HARDENED]: '已加固',
  [RecordingStatus.FAILED]: '失败',
}

export const RecordingsPage: React.FC = () => {
  const navigate = useNavigate()
  const [recordings, setRecordings] = useState<Recording[]>([])
  const [projects, setProjects] = useState<Project[]>([])
  const [loading, setLoading] = useState(false)
  const [filterProjectId, setFilterProjectId] = useState<string | undefined>(undefined)
  const [filterStatus, setFilterStatus] = useState<string | undefined>(undefined)

  // 新建录制弹窗
  const [createModalVisible, setCreateModalVisible] = useState(false)
  const [createLoading, setCreateLoading] = useState(false)
  const [createForm] = Form.useForm()

  // 加固弹窗
  const [hardenModalVisible, setHardenModalVisible] = useState(false)
  const [hardenLoading, setHardenLoading] = useState(false)
  const [hardenTarget, setHardenTarget] = useState<Recording | null>(null)
  const [hardenGoal, setHardenGoal] = useState('')

  // 加载录制列表
  const loadRecordings = async () => {
    setLoading(true)
    try {
      const params: { projectId?: string; status?: string } = {}
      if (filterProjectId) params.projectId = filterProjectId
      if (filterStatus) params.status = filterStatus
      const res = await recordingApi.list(params)
      setRecordings(res.data)
    } catch (error) {
      message.error('加载录制列表失败')
    } finally {
      setLoading(false)
    }
  }

  // 加载项目列表
  const loadProjects = async () => {
    try {
      const res = await projectApi.getAll()
      setProjects(res.data)
    } catch (error) {
      message.error('加载项目列表失败')
    }
  }

  useEffect(() => {
    loadProjects()
  }, [])

  useEffect(() => {
    loadRecordings()
  }, [filterProjectId, filterStatus])

  // 新建录制
  const handleCreate = async () => {
    try {
      const values = await createForm.validateFields()
      setCreateLoading(true)
      const res = await recordingApi.start({
        projectId: values.projectId,
        name: values.name,
        targetUrl: values.targetUrl,
        goal: values.goal,
      })
      message.success('录制已创建')
      setCreateModalVisible(false)
      createForm.resetFields()
      loadRecordings()
      // 导航到详情页
      if (res.data?.recordingId) {
        navigate(`/recordings/${res.data.recordingId}`)
      }
    } catch (error) {
      message.error('创建录制失败')
    } finally {
      setCreateLoading(false)
    }
  }

  // 加固
  const handleHarden = async () => {
    if (!hardenTarget) return
    setHardenLoading(true)
    // 先关闭弹窗，提示正在执行
    setHardenModalVisible(false)
    const targetId = hardenTarget.id
    setHardenTarget(null)
    setHardenGoal('')
    message.info('加固正在执行，请稍候...')
    // 立即更新列表中对应录制的状态为"加固中"
    setRecordings(prev =>
      prev.map(r => r.id === targetId ? { ...r, status: RecordingStatus.HARDENING } : r)
    )
    try {
      await recordingApi.harden(targetId, {
        goalOverride: hardenGoal || undefined,
      })
      message.success('加固完成')
      loadRecordings()
    } catch (error: any) {
      const errMsg = error?.response?.data?.error || '加固失败'
      message.error(errMsg)
      loadRecordings()
    } finally {
      setHardenLoading(false)
    }
  }

  // 停止录制
  const handleStop = async (id: string) => {
    Modal.confirm({
      title: '停止录制',
      content: '确定要停止此录制吗？停止后浏览器将关闭，操作记录将被保存。',
      okText: '停止',
      cancelText: '取消',
      onOk: async () => {
        try {
          await recordingApi.stop(id)
          message.success('录制已停止')
          loadRecordings()
        } catch (error) {
          message.error('停止录制失败')
        }
      },
    })
  }

  // 删除录制
  const handleDelete = (id: string) => {
    Modal.confirm({
      title: '确认删除',
      content: '确定要删除此录制吗？删除后不可恢复。',
      onOk: async () => {
        try {
          await recordingApi.delete(id)
          message.success('删除成功')
          loadRecordings()
        } catch (error) {
          message.error('删除失败')
        }
      },
    })
  }

  // 打开加固弹窗
  const openHardenModal = (recording: Recording) => {
    setHardenTarget(recording)
    setHardenGoal(recording.goal || '')
    setHardenModalVisible(true)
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

  const columns = [
    {
      title: '名称',
      dataIndex: 'name',
      key: 'name',
      render: (text: string, record: Recording) => (
        <a onClick={() => navigate(`/recordings/${record.id}`)}>{text}</a>
      ),
    },
    {
      title: '目标 URL',
      dataIndex: 'targetUrl',
      key: 'targetUrl',
      ellipsis: true,
      width: 250,
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 100,
      render: (status: RecordingStatus) => (
        <Tag color={statusColorMap[status]}>{statusLabelMap[status] || status}</Tag>
      ),
      filters: [
        { text: '录制中', value: RecordingStatus.RECORDING },
        { text: '已停止', value: RecordingStatus.STOPPED },
        { text: '加固中', value: RecordingStatus.HARDENING },
        { text: '已加固', value: RecordingStatus.HARDENED },
        { text: '失败', value: RecordingStatus.FAILED },
      ],
      onFilter: (value: any, record: Recording) => record.status === value,
    },
    {
      title: '步骤数',
      dataIndex: 'stepCount',
      key: 'stepCount',
      width: 80,
      render: (count: number) => count || 0,
    },
    {
      title: '时长',
      dataIndex: 'durationMs',
      key: 'durationMs',
      width: 120,
      render: (ms: number) => (ms ? formatDuration(ms) : '-'),
    },
    {
      title: '关联测试',
      dataIndex: 'testId',
      key: 'testId',
      width: 120,
      render: (testId: string | undefined) =>
        testId ? (
          <a onClick={() => navigate(`/test-assets/testcases/${testId}/edit`)}>{testId.slice(0, 8)}</a>
        ) : (
          '-'
        ),
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 180,
    },
    {
      title: '操作',
      key: 'action',
      width: 160,
      render: (_: any, record: Recording) => (
        <Space size="small">
          <Button
            type="link"
            size="small"
            icon={<EyeOutlined />}
            onClick={() => navigate(`/recordings/${record.id}`)}
          />
          {record.status === RecordingStatus.RECORDING && (
            <Button
              type="link"
              size="small"
              icon={<PauseCircleOutlined />}
              onClick={() => handleStop(record.id)}
              title="停止录制"
              style={{ color: '#faad14' }}
            />
          )}
          {record.status === RecordingStatus.STOPPED && (
            <Button
              type="link"
              size="small"
              icon={<ThunderboltOutlined />}
              onClick={() => openHardenModal(record)}
              title="加固"
            />
          )}
          <Button
            type="link"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={() => handleDelete(record.id)}
          />
        </Space>
      ),
    },
  ]

  return (
    <div>
      <h1>录制管理</h1>

      {/* 筛选和操作区 */}
      <Card style={{ marginBottom: '16px' }}>
        <Row gutter={16} align="middle">
          <Col xs={24} sm={12} md={6}>
            <Select
              placeholder="按项目筛选"
              allowClear
              value={filterProjectId}
              onChange={(value) => setFilterProjectId(value)}
              options={projects.map((p) => ({ label: p.name, value: p.id }))}
              style={{ width: '100%' }}
            />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Select
              placeholder="按状态筛选"
              allowClear
              value={filterStatus}
              onChange={(value) => setFilterStatus(value)}
              options={[
                { label: '录制中', value: RecordingStatus.RECORDING },
                { label: '已停止', value: RecordingStatus.STOPPED },
                { label: '加固中', value: RecordingStatus.HARDENING },
                { label: '已加固', value: RecordingStatus.HARDENED },
                { label: '失败', value: RecordingStatus.FAILED },
              ]}
              style={{ width: '100%' }}
            />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Button block onClick={loadRecordings} icon={<ReloadOutlined />}>
              刷新
            </Button>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Button
              block
              type="primary"
              icon={<PlusOutlined />}
              onClick={() => setCreateModalVisible(true)}
            >
              新建录制
            </Button>
          </Col>
        </Row>
      </Card>

      {/* 录制列表 */}
      <Card>
        <Table
          columns={columns}
          dataSource={recordings}
          rowKey="id"
          loading={loading}
          pagination={{ pageSize: 20 }}
        />
      </Card>

      {/* 新建录制弹窗 */}
      <Modal
        title="新建录制"
        open={createModalVisible}
        onOk={handleCreate}
        onCancel={() => {
          setCreateModalVisible(false)
          createForm.resetFields()
        }}
        confirmLoading={createLoading}
        okText="开始录制"
        cancelText="取消"
      >
        <Form form={createForm} layout="vertical">
          <Form.Item
            label="项目"
            name="projectId"
            rules={[{ required: true, message: '请选择项目' }]}
          >
            <Select
              placeholder="选择项目"
              options={projects.map((p) => ({ label: p.name, value: p.id }))}
            />
          </Form.Item>
          <Form.Item
            label="录制名称"
            name="name"
            rules={[{ required: true, message: '请输入录制名称' }]}
          >
            <Input placeholder="例如：用户登录流程" />
          </Form.Item>
          <Form.Item
            label="目标 URL"
            name="targetUrl"
            rules={[{ required: true, message: '请输入目标 URL' }]}
          >
            <Input placeholder="https://example.com" />
          </Form.Item>
          <Form.Item label="目标描述" name="goal">
            <Input.TextArea placeholder="描述录制的目标（可选）" rows={3} />
          </Form.Item>
        </Form>
      </Modal>

      {/* 加固弹窗 */}
      <Modal
        title="AI 加固"
        open={hardenModalVisible}
        onOk={handleHarden}
        onCancel={() => {
          setHardenModalVisible(false)
          setHardenTarget(null)
          setHardenGoal('')
        }}
        confirmLoading={hardenLoading}
        okText="开始加固"
        cancelText="取消"
      >
        {hardenTarget && (
          <div>
            <Descriptions column={1} style={{ marginBottom: '16px' }}>
              <Descriptions.Item label="录制名称">{hardenTarget.name}</Descriptions.Item>
              <Descriptions.Item label="目标 URL">{hardenTarget.targetUrl}</Descriptions.Item>
              <Descriptions.Item label="步骤数">{hardenTarget.stepCount}</Descriptions.Item>
              <Descriptions.Item label="时长">
                {hardenTarget.durationMs ? formatDuration(hardenTarget.durationMs) : '-'}
              </Descriptions.Item>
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
          </div>
        )}
      </Modal>
    </div>
  )
}
