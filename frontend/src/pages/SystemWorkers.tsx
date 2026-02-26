import React, { useEffect, useState } from 'react'
import {
  Card,
  Table,
  Button,
  Space,
  Statistic,
  Row,
  Col,
  Spin,
  message,
  Modal,
  Tag,
  Tooltip,
} from 'antd'
import { PlayCircleOutlined, PauseOutlined, ReloadOutlined } from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import { systemApi, runApi } from '../api'
import { Worker, QueueStats, Run } from '../types'

export const SystemWorkers: React.FC = () => {
  const navigate = useNavigate()
  const [queueStats, setQueueStats] = useState<QueueStats | null>(null)
  const [workers, setWorkers] = useState<Worker[]>([])
  const [failedRuns, setFailedRuns] = useState<Run[]>([])
  const [loading, setLoading] = useState(false)
  const [queueActionLoading, setQueueActionLoading] = useState(false)

  // 加载数据
  const loadData = async () => {
    setLoading(true)
    try {
      const [queueRes, workersRes, runsRes] = await Promise.all([
        systemApi.getQueueStats(),
        systemApi.getWorkers(),
        runApi.getAll({ result: 'ERROR' }),
      ])

      setQueueStats(queueRes.data)
      setWorkers(workersRes.data)
      setFailedRuns(runsRes.data.slice(0, 10))
    } catch (error) {
      message.error('加载数据失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadData()
    // 每 5 秒刷新一次
    const interval = setInterval(loadData, 5000)
    return () => clearInterval(interval)
  }, [])

  // 暂停队列
  const handlePauseQueue = async () => {
    setQueueActionLoading(true)
    try {
      await systemApi.pauseQueue()
      message.success('队列已暂停')
      loadData()
    } catch (error) {
      message.error('暂停队列失败')
    } finally {
      setQueueActionLoading(false)
    }
  }

  // 恢复队列
  const handleResumeQueue = async () => {
    setQueueActionLoading(true)
    try {
      await systemApi.resumeQueue()
      message.success('队列已恢复')
      loadData()
    } catch (error) {
      message.error('恢复队列失败')
    } finally {
      setQueueActionLoading(false)
    }
  }

  // 重试失败运行
  const handleRetryFailedRuns = () => {
    Modal.confirm({
      title: '重试失败运行',
      content: `确定要重试 ${failedRuns.length} 个失败的运行吗？`,
      onOk: async () => {
        try {
          // TODO: 实现重试逻辑
          message.success('已添加到重试队列')
          loadData()
        } catch (error) {
          message.error('重试失败')
        }
      },
    })
  }

  // Worker 表格列
  const workerColumns = [
    {
      title: 'Worker 名称',
      dataIndex: 'name',
      key: 'name',
    },
    {
      title: '并发数',
      dataIndex: 'concurrency',
      key: 'concurrency',
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      render: (status: string) => (
        <Tag color={status === 'online' ? 'green' : 'red'}>
          {status === 'online' ? '在线' : '离线'}
        </Tag>
      ),
    },
    {
      title: '正在执行 Run',
      dataIndex: 'current_run_id',
      key: 'current_run_id',
      render: (runId: string | undefined) => {
        if (!runId) return '空闲'
        return (
          <a onClick={() => navigate(`/runs/${runId}`)}>
            {runId.slice(0, 8)}
          </a>
        )
      },
    },
    {
      title: '已执行 Run 数',
      dataIndex: 'run_count',
      key: 'run_count',
    },
    {
      title: '最后心跳',
      dataIndex: 'last_heartbeat',
      key: 'last_heartbeat',
      render: (time: string) => {
        const diff = new Date().getTime() - new Date(time).getTime()
        const minutes = Math.floor(diff / 1000 / 60)
        return `${minutes} 分钟前`
      },
    },
  ]

  // 失败运行表格列
  const failedRunsColumns = [
    {
      title: 'Run ID',
      dataIndex: 'id',
      key: 'id',
      render: (id: string) => (
        <a onClick={() => navigate(`/runs/${id}`)}>
          {id.slice(0, 8)}
        </a>
      ),
    },
    {
      title: '项目',
      dataIndex: 'projectName',
      key: 'projectName',
    },
    {
      title: '用例',
      dataIndex: 'caseName',
      key: 'caseName',
    },
    {
      title: '失败原因',
      dataIndex: 'error_message',
      key: 'error_message',
      render: (msg: string | undefined) => (
        <Tooltip title={msg}>{msg?.slice(0, 30)}...</Tooltip>
      ),
    },
    {
      title: '创建时间',
      dataIndex: 'createdAt',
      key: 'createdAt',
    },
  ]

  return (
    <Spin spinning={loading}>
      <div>
        <h1>执行器与队列</h1>

        {/* 队列统计 */}
        <Card style={{ marginBottom: '24px' }}>
          <h2>队列状态</h2>
          <Row gutter={16}>
            <Col xs={24} sm={12} md={6}>
              <Statistic
                title="队列长度"
                value={queueStats?.length || 0}
                suffix="个任务"
              />
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Statistic
                title="消费速率"
                value={queueStats?.throughput || 0}
                suffix="tasks/min"
              />
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Statistic
                title="队列状态"
                value={queueStats?.status === 'running' ? '运行中' : '已暂停'}
                valueStyle={{
                  color: queueStats?.status === 'running' ? '#52c41a' : '#ff4d4f',
                }}
              />
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Space direction="vertical">
                {queueStats?.status === 'running' ? (
                  <Button
                    danger
                    icon={<PauseOutlined />}
                    onClick={handlePauseQueue}
                    loading={queueActionLoading}
                  >
                    暂停队列
                  </Button>
                ) : (
                  <Button
                    type="primary"
                    icon={<PlayCircleOutlined />}
                    onClick={handleResumeQueue}
                    loading={queueActionLoading}
                  >
                    恢复队列
                  </Button>
                )}
              </Space>
            </Col>
          </Row>
        </Card>

        {/* Worker 列表 */}
        <Card style={{ marginBottom: '24px' }}>
          <h2>Worker 列表</h2>
          <Table
            columns={workerColumns}
            dataSource={workers}
            rowKey="id"
            pagination={{ pageSize: 20 }}
          />
        </Card>

        {/* 失败运行列表 */}
        <Card>
          <h2>失败运行</h2>
          <div style={{ marginBottom: '16px' }}>
            <Space>
              <span>共 {failedRuns.length} 个失败运行</span>
              <Button
                onClick={handleRetryFailedRuns}
                disabled={failedRuns.length === 0}
              >
                重试所有失败运行
              </Button>
              <Button icon={<ReloadOutlined />} onClick={loadData}>
                刷新
              </Button>
            </Space>
          </div>
          <Table
            columns={failedRunsColumns}
            dataSource={failedRuns}
            rowKey="id"
            pagination={{ pageSize: 10 }}
          />
        </Card>
      </div>
    </Spin>
  )
}
