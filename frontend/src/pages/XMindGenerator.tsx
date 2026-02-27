import React, { useState, useEffect } from 'react'
import {
  Card, Button, Select, Radio, Input, Checkbox, Space, message, Spin,
  Table, Tag, Tooltip, Row, Col, Upload,
} from 'antd'
import {
  DownloadOutlined, ThunderboltOutlined, DeleteOutlined,
  FileTextOutlined, ReloadOutlined, UploadOutlined, InboxOutlined,
} from '@ant-design/icons'
import { xmindApi, projectApi, snapshotApi, recordingApi } from '../api/index.ts'
import { XMindPreview } from '../components/XMindPreview.tsx'
import type { XMindTask, XMindTree, PageSnapshot, Recording, Project } from '../types/index.ts'

const { TextArea } = Input
const { Dragger } = Upload

type SourceType = 'SNAPSHOT' | 'RECORDING' | 'BATCH' | 'COMBINED' | 'REQUIREMENT'

export const XMindGenerator: React.FC = () => {
  // 项目
  const [projects, setProjects] = useState<Project[]>([])
  const [selectedProject, setSelectedProject] = useState<string>('')

  // 数据源
  const [sourceType, setSourceType] = useState<SourceType>('SNAPSHOT')
  const [snapshots, setSnapshots] = useState<PageSnapshot[]>([])
  const [recordings, setRecordings] = useState<Recording[]>([])
  const [selectedSnapshotIds, setSelectedSnapshotIds] = useState<string[]>([])
  const [selectedRecordingIds, setSelectedRecordingIds] = useState<string[]>([])
  const [batchUrls, setBatchUrls] = useState('')
  const [uploadFile, setUploadFile] = useState<File | null>(null)

  // 配置
  const [depth, setDepth] = useState(4)
  const [scenarioTypes, setScenarioTypes] = useState<string[]>(['positive', 'negative', 'boundary'])
  const [customRequirements, setCustomRequirements] = useState('')

  // 状态
  const [generating, setGenerating] = useState(false)
  const [loadingData, setLoadingData] = useState(false)
  const [previewTree, setPreviewTree] = useState<XMindTree | null>(null)
  const [currentTaskId, setCurrentTaskId] = useState<string | null>(null)
  const [tasks, setTasks] = useState<XMindTask[]>([])

  // 加载项目列表
  useEffect(() => {
    projectApi.getAll()
      .then(res => setProjects(res.data))
      .catch(err => {
        console.error('加载项目列表失败:', err)
        message.error('加载项目列表失败')
      })
  }, [])

  // 项目切换时加载快照和录制
  useEffect(() => {
    if (!selectedProject) return
    // 切换项目时清空已选
    setSelectedSnapshotIds([])
    setSelectedRecordingIds([])
    setSnapshots([])
    setRecordings([])
    setLoadingData(true)

    Promise.all([
      snapshotApi.getByProjectId(selectedProject)
        .then(res => {
          const data = Array.isArray(res.data) ? res.data : []
          setSnapshots(data)
          console.log(`已加载 ${data.length} 个快照`)
        })
        .catch(err => {
          console.error('加载快照列表失败:', err)
          message.error('加载快照列表失败: ' + (err.response?.data?.error || err.message))
        }),
      recordingApi.list({ projectId: selectedProject })
        .then(res => {
          const data = Array.isArray(res.data) ? res.data : []
          setRecordings(data)
          console.log(`已加载 ${data.length} 个录制`)
        })
        .catch(err => {
          console.error('加载录制列表失败:', err)
          message.error('加载录制列表失败: ' + (err.response?.data?.error || err.message))
        }),
    ]).finally(() => setLoadingData(false))

    loadTasks()
  }, [selectedProject])

  const loadTasks = () => {
    if (!selectedProject) return
    xmindApi.listTasks(selectedProject)
      .then(res => setTasks(Array.isArray(res.data) ? res.data : []))
      .catch(err => console.error('加载任务列表失败:', err))
  }

  const handleGenerate = async () => {
    if (!selectedProject) {
      message.warning('请先选择项目')
      return
    }

    const config = {
      depth,
      scenarioTypes,
      customRequirements: customRequirements || undefined,
    }

    setGenerating(true)
    setPreviewTree(null)

    try {
      let res: any

      switch (sourceType) {
        case 'SNAPSHOT':
          if (selectedSnapshotIds.length === 0) {
            message.warning('请选择至少一个页面快照')
            setGenerating(false)
            return
          }
          res = await xmindApi.generate({
            projectId: selectedProject,
            sourceType: 'SNAPSHOT',
            snapshotIds: selectedSnapshotIds,
            config,
          })
          break

        case 'RECORDING':
          if (selectedRecordingIds.length === 0) {
            message.warning('请选择至少一个录制记录')
            setGenerating(false)
            return
          }
          res = await xmindApi.generate({
            projectId: selectedProject,
            sourceType: 'RECORDING',
            recordingIds: selectedRecordingIds,
            config,
          })
          break

        case 'BATCH': {
          const urls = batchUrls.split('\n').map(u => u.trim()).filter(u => u)
          if (urls.length === 0) {
            message.warning('请输入至少一个 URL')
            setGenerating(false)
            return
          }
          res = await xmindApi.generateBatch({
            projectId: selectedProject,
            urls,
            config,
          })
          break
        }

        case 'COMBINED':
          res = await xmindApi.generate({
            projectId: selectedProject,
            sourceType: 'COMBINED',
            snapshotIds: selectedSnapshotIds.length > 0 ? selectedSnapshotIds : undefined,
            recordingIds: selectedRecordingIds.length > 0 ? selectedRecordingIds : undefined,
            config,
          })
          break

        case 'REQUIREMENT':
          if (!uploadFile) {
            message.warning('请上传需求文档')
            setGenerating(false)
            return
          }
          res = await xmindApi.generateFromDocument(uploadFile, selectedProject, config)
          break
      }

      const task: XMindTask = res.data
      setCurrentTaskId(task.taskId)

      if (task.status === 'COMPLETED') {
        message.success(`生成完成！模块: ${task.totalModules}, 用例: ${task.totalCases}`)
        loadPreview(task.taskId)
      } else if (task.status === 'FAILED') {
        message.error(`生成失败: ${task.errorMessage}`)
      }

      loadTasks()
    } catch (err: any) {
      message.error('生成失败: ' + (err.response?.data?.error || err.message))
    } finally {
      setGenerating(false)
    }
  }

  const loadPreview = async (taskId: string) => {
    try {
      const res = await xmindApi.getPreview(taskId)
      setPreviewTree(res.data as XMindTree)
    } catch {
      message.warning('加载预览失败')
    }
  }

  const handleDownload = async (taskId: string) => {
    try {
      const res = await xmindApi.download(taskId)
      const blob = new Blob([res.data], { type: 'application/octet-stream' })
      const url = window.URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `testcases_${taskId.substring(0, 8)}.xmind`
      link.click()
      window.URL.revokeObjectURL(url)
      message.success('下载成功')
    } catch {
      message.error('下载失败')
    }
  }

  const handleDeleteTask = async (taskId: string) => {
    try {
      await xmindApi.deleteTask(taskId)
      message.success('已删除')
      loadTasks()
      if (currentTaskId === taskId) {
        setPreviewTree(null)
        setCurrentTaskId(null)
      }
    } catch {
      message.error('删除失败')
    }
  }

  const scenarioOptions = [
    { label: '正向场景', value: 'positive' },
    { label: '反向场景', value: 'negative' },
    { label: '边界测试', value: 'boundary' },
    { label: '安全测试', value: 'security' },
  ]

  const taskColumns = [
    {
      title: '来源',
      dataIndex: 'sourceType',
      width: 100,
      render: (v: string) => {
        const map: Record<string, { color: string; text: string }> = {
          SNAPSHOT: { color: 'blue', text: '快照' },
          RECORDING: { color: 'green', text: '录制' },
          BATCH: { color: 'purple', text: '批量' },
          COMBINED: { color: 'orange', text: '融合' },
          REQUIREMENT: { color: 'cyan', text: '需求文档' },
        }
        const item = map[v] || { color: 'default', text: v }
        return <Tag color={item.color}>{item.text}</Tag>
      },
    },
    {
      title: '状态',
      dataIndex: 'status',
      width: 100,
      render: (v: string) => {
        const colors: Record<string, string> = {
          COMPLETED: 'success', FAILED: 'error', GENERATING: 'processing', PENDING: 'default',
        }
        return <Tag color={colors[v] || 'default'}>{v}</Tag>
      },
    },
    { title: '模块', dataIndex: 'totalModules', width: 60 },
    { title: '用例', dataIndex: 'totalCases', width: 60 },
    {
      title: '耗时',
      dataIndex: 'generationDurationMs',
      width: 80,
      render: (v: number) => v ? `${(v / 1000).toFixed(1)}s` : '-',
    },
    {
      title: '操作',
      width: 180,
      render: (_: any, record: XMindTask) => (
        <Space size="small">
          {record.status === 'COMPLETED' && (
            <>
              <Tooltip title="预览">
                <Button size="small" icon={<FileTextOutlined />}
                  onClick={() => { setCurrentTaskId(record.taskId); loadPreview(record.taskId) }} />
              </Tooltip>
              <Tooltip title="下载 XMind">
                <Button size="small" type="primary" icon={<DownloadOutlined />}
                  onClick={() => handleDownload(record.taskId)} />
              </Tooltip>
            </>
          )}
          <Tooltip title="删除">
            <Button size="small" danger icon={<DeleteOutlined />}
              onClick={() => handleDeleteTask(record.taskId)} />
          </Tooltip>
        </Space>
      ),
    },
  ]

  return (
    <div style={{ padding: 24 }}>
      <h2 style={{ marginBottom: 24 }}>XMind 测试用例生成</h2>

      <Row gutter={24}>
        {/* 左侧：配置 */}
        <Col span={10}>
          {/* 项目选择 */}
          <Card title="项目选择" size="small" style={{ marginBottom: 16 }}>
            <Select
              style={{ width: '100%' }}
              placeholder="选择项目"
              value={selectedProject || undefined}
              onChange={setSelectedProject}
              options={projects.map(p => ({ label: p.name, value: p.id }))}
            />
          </Card>

          {/* 数据源选择 */}
          <Card title="数据源" size="small" style={{ marginBottom: 16 }}>
            <Radio.Group
              value={sourceType}
              onChange={e => setSourceType(e.target.value)}
              style={{ marginBottom: 16 }}
            >
              <Radio.Button value="SNAPSHOT">页面快照</Radio.Button>
              <Radio.Button value="RECORDING">录制</Radio.Button>
              <Radio.Button value="BATCH">批量 URL</Radio.Button>
              <Radio.Button value="COMBINED">综合</Radio.Button>
              <Radio.Button value="REQUIREMENT">需求文档</Radio.Button>
            </Radio.Group>

            {(sourceType === 'SNAPSHOT' || sourceType === 'COMBINED') && (
              <div style={{ marginBottom: 12 }}>
                <div style={{ marginBottom: 4, fontSize: 13, color: '#666' }}>选择页面快照：</div>
                <Select
                  mode="multiple"
                  style={{ width: '100%' }}
                  placeholder="选择快照（可多选）"
                  value={selectedSnapshotIds}
                  onChange={setSelectedSnapshotIds}
                  loading={loadingData}
                  notFoundContent={loadingData ? <Spin size="small" /> : '该项目暂无快照，请先在"获取快照"页面采集'}
                  options={snapshots.map(s => ({
                    label: `${s.title || s.url} (${s.totalElements || 0} 元素)`,
                    value: s.id,
                  }))}
                  maxTagCount={3}
                />
              </div>
            )}

            {(sourceType === 'RECORDING' || sourceType === 'COMBINED') && (
              <div style={{ marginBottom: 12 }}>
                <div style={{ marginBottom: 4, fontSize: 13, color: '#666' }}>选择录制记录：</div>
                <Select
                  mode="multiple"
                  style={{ width: '100%' }}
                  placeholder="选择录制（可多选）"
                  value={selectedRecordingIds}
                  onChange={setSelectedRecordingIds}
                  loading={loadingData}
                  notFoundContent={loadingData ? <Spin size="small" /> : '该项目暂无录制，请先在"录制管理"中录制'}
                  options={recordings
                    .filter(r => r.status === 'STOPPED' || r.status === 'HARDENED')
                    .map(r => ({
                      label: `${r.name} (${r.stepCount} 步)`,
                      value: r.id,
                    }))}
                  maxTagCount={3}
                />
              </div>
            )}

            {sourceType === 'BATCH' && (
              <div>
                <div style={{ marginBottom: 4, fontSize: 13, color: '#666' }}>输入 URL（每行一个）：</div>
                <TextArea
                  rows={4}
                  placeholder={'https://example.com/login\nhttps://example.com/register'}
                  value={batchUrls}
                  onChange={e => setBatchUrls(e.target.value)}
                />
              </div>
            )}

            {sourceType === 'REQUIREMENT' && (
              <div>
                <Dragger
                  accept=".docx,.pdf,.md,.txt"
                  maxCount={1}
                  beforeUpload={(file) => {
                    const isValid = /\.(docx|pdf|md|txt)$/i.test(file.name)
                    if (!isValid) {
                      message.error('仅支持 .docx、.pdf、.md、.txt 格式')
                      return Upload.LIST_IGNORE
                    }
                    if (file.size > 10 * 1024 * 1024) {
                      message.error('文件大小不能超过 10MB')
                      return Upload.LIST_IGNORE
                    }
                    setUploadFile(file)
                    return false // 阻止自动上传
                  }}
                  onRemove={() => { setUploadFile(null) }}
                  fileList={uploadFile ? [{
                    uid: '-1',
                    name: uploadFile.name,
                    status: 'done',
                    size: uploadFile.size,
                  }] : []}
                >
                  <p className="ant-upload-drag-icon">
                    <InboxOutlined />
                  </p>
                  <p className="ant-upload-text">点击或拖拽上传需求文档</p>
                  <p className="ant-upload-hint">支持 .docx、.pdf、.md、.txt 格式，最大 10MB</p>
                </Dragger>
              </div>
            )}
          </Card>

          {/* 生成配置 */}
          <Card title="生成配置" size="small" style={{ marginBottom: 16 }}>
            <div style={{ marginBottom: 12 }}>
              <span style={{ marginRight: 8, fontSize: 13 }}>用例树深度:</span>
              <Select value={depth} onChange={setDepth} style={{ width: 120 }}>
                <Select.Option value={3}>3 层</Select.Option>
                <Select.Option value={4}>4 层（推荐）</Select.Option>
                <Select.Option value={5}>5 层</Select.Option>
              </Select>
            </div>

            <div style={{ marginBottom: 12 }}>
              <div style={{ marginBottom: 4, fontSize: 13 }}>场景覆盖:</div>
              <Checkbox.Group
                options={scenarioOptions}
                value={scenarioTypes}
                onChange={v => setScenarioTypes(v as string[])}
              />
            </div>

            <div>
              <div style={{ marginBottom: 4, fontSize: 13 }}>自定义需求（可选）:</div>
              <TextArea
                rows={2}
                placeholder="如：重点关注登录模块的安全测试"
                value={customRequirements}
                onChange={e => setCustomRequirements(e.target.value)}
              />
            </div>
          </Card>

          <Button
            type="primary"
            icon={<ThunderboltOutlined />}
            size="large"
            block
            loading={generating}
            onClick={handleGenerate}
          >
            {generating ? '正在生成...' : '生成 XMind 用例'}
          </Button>
        </Col>

        {/* 右侧：预览和历史 */}
        <Col span={14}>
          {/* 预览 */}
          <Card
            title="用例树预览"
            size="small"
            style={{ marginBottom: 16 }}
            extra={currentTaskId && (
              <Button
                icon={<DownloadOutlined />}
                size="small"
                type="primary"
                onClick={() => handleDownload(currentTaskId!)}
              >
                下载 XMind
              </Button>
            )}
          >
            {generating ? (
              <div style={{ textAlign: 'center', padding: 40 }}>
                <Spin size="large" />
                <div style={{ marginTop: 16, color: '#666' }}>
                  正在调用 AI 生成测试用例树...
                </div>
              </div>
            ) : (
              <div style={{ maxHeight: 500, overflow: 'auto' }}>
                <XMindPreview tree={previewTree} />
              </div>
            )}
          </Card>

          {/* 历史任务 */}
          <Card
            title="生成历史"
            size="small"
            extra={
              <Button size="small" icon={<ReloadOutlined />} onClick={loadTasks}>
                刷新
              </Button>
            }
          >
            <Table
              dataSource={tasks}
              columns={taskColumns}
              rowKey="taskId"
              size="small"
              pagination={{ pageSize: 5 }}
            />
          </Card>
        </Col>
      </Row>
    </div>
  )
}
