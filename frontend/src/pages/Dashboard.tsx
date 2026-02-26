import React, { useEffect, useState } from 'react'
import {
  Row,
  Col,
  Card,
  Statistic,
  Table,
  Space,
  Button,
  Spin,
  message,
  Segmented,
} from 'antd'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  ClockCircleOutlined,
  ExclamationCircleOutlined,
  ReloadOutlined,
} from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import { dashboardApi, systemApi } from '../api'
import { RunStats, ResultStats, FlakyTestCase, FailedRunTop, QueueStats, Worker } from '../types'

export const Dashboard: React.FC = () => {
  const navigate = useNavigate()
  const [loading, setLoading] = useState(false)
  const [range, setRange] = useState<'today' | 'week' | 'month'>('today')

  // 统计数据
  const [runStats, setRunStats] = useState<RunStats | null>(null)
  const [resultStats, setResultStats] = useState<ResultStats | null>(null)
  const [flakyList, setFlakyList] = useState<FlakyTestCase[]>([])
  const [failedTop, setFailedTop] = useState<FailedRunTop[]>([])
  const [queueStats, setQueueStats] = useState<QueueStats | null>(null)
  const [workers, setWorkers] = useState<Worker[]>([])

  // 加载数据
  const loadDashboardData = async () => {
    setLoading(true)
    try {
      // 各 API 独立容错，避免某个接口失败导致全部数据丢失
      const safeCall = async <T,>(fn: () => Promise<{ data: T }>, fallback: T): Promise<T> => {
        try {
          const res = await fn()
          return res.data
        } catch {
          return fallback
        }
      }

      const [runStatsData, resultStatsData, flakyData, failedData, queueData, workersData] = await Promise.all([
        safeCall(() => dashboardApi.getRunStats(range), null as RunStats | null),
        safeCall(() => dashboardApi.getResultStats(), null as ResultStats | null),
        safeCall(() => dashboardApi.getFlakyList(7, 10), [] as FlakyTestCase[]),
        safeCall(() => dashboardApi.getFailedTop(5), [] as FailedRunTop[]),
        safeCall(() => systemApi.getQueueStats(), null as QueueStats | null),
        safeCall(() => systemApi.getWorkers(), [] as Worker[]),
      ])

      setRunStats(runStatsData)
      setResultStats(resultStatsData)
      setFlakyList(flakyData)
      setFailedTop(failedData)
      setQueueStats(queueData)
      setWorkers(workersData)
    } catch (error) {
      message.error('加载仪表板数据失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadDashboardData()
  }, [range])

  // 运行统计表格列定义
  const flakyColumns = [
    {
      title: '用例名',
      dataIndex: 'case_name',
      key: 'case_name',
      render: (text: string, record: FlakyTestCase) => (
        <a onClick={() => navigate(`/test-assets/testcases/${record.case_id}`)}>
          {text}
        </a>
      ),
    },
    {
      title: '失败率',
      dataIndex: 'failure_rate',
      key: 'failure_rate',
      render: (rate: number) => `${rate.toFixed(1)}%`,
    },
    {
      title: '失败次数',
      dataIndex: 'failure_count',
      key: 'failure_count',
    },
    {
      title: '最后失败时间',
      dataIndex: 'last_failure_time',
      key: 'last_failure_time',
    },
  ]

  const failedTopColumns = [
    {
      title: '项目',
      dataIndex: 'project_name',
      key: 'project_name',
    },
    {
      title: '用例',
      dataIndex: 'case_name',
      key: 'case_name',
      render: (text: string, record: FailedRunTop) => (
        <a onClick={() => navigate(`/test-assets/testcases/${record.case_id}`)}>
          {text}
        </a>
      ),
    },
    {
      title: '失败次数',
      dataIndex: 'failure_count',
      key: 'failure_count',
    },
    {
      title: '最后失败时间',
      dataIndex: 'last_failure_time',
      key: 'last_failure_time',
    },
  ]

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
        <span style={{ color: status === 'online' ? '#52c41a' : '#ff4d4f' }}>
          {status === 'online' ? '在线' : '离线'}
        </span>
      ),
    },
    {
      title: '执行 Run 数',
      dataIndex: 'run_count',
      key: 'run_count',
    },
    {
      title: '最后心跳',
      dataIndex: 'last_heartbeat',
      key: 'last_heartbeat',
    },
  ]

  return (
    <Spin spinning={loading}>
      <div>
        <div style={{ marginBottom: '24px', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <h1>仪表盘</h1>
          <Space>
            <Segmented
              value={range}
              onChange={(value) => setRange(value as any)}
              options={[
                { label: '今日', value: 'today' },
                { label: '本周', value: 'week' },
                { label: '本月', value: 'month' },
              ]}
            />
            <Button icon={<ReloadOutlined />} onClick={loadDashboardData}>
              刷新
            </Button>
          </Space>
        </div>

        {/* 运行统计卡片 */}
        <Row gutter={[16, 16]} style={{ marginBottom: '24px' }}>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="总运行数"
                value={runStats?.total || 0}
                prefix={<ClockCircleOutlined />}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="排队中"
                value={runStats?.queued || 0}
                valueStyle={{ color: '#faad14' }}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="运行中"
                value={runStats?.running || 0}
                valueStyle={{ color: '#1890ff' }}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="已完成"
                value={runStats?.done || 0}
                valueStyle={{ color: '#52c41a' }}
              />
            </Card>
          </Col>
        </Row>

        {/* 结果统计 */}
        <Row gutter={[16, 16]} style={{ marginBottom: '24px' }}>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="通过率"
                value={resultStats?.pass_rate || 0}
                suffix="%"
                valueStyle={{ color: '#52c41a' }}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="通过数"
                value={resultStats?.pass_count || 0}
                prefix={<CheckCircleOutlined />}
              />
            </Card>
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Card>
              <Statistic
                title="失败数"
                value={resultStats?.fail_count || 0}
                prefix={<CloseCircleOutlined />}
              />
            </Card>
          </Col>
        </Row>

        {/* Flaky 指标 */}
        <Card style={{ marginBottom: '24px' }}>
          <h2>Flaky 用例（近 7 天）</h2>
          <Table
            columns={flakyColumns}
            dataSource={flakyList}
            rowKey="case_id"
            pagination={{ pageSize: 10 }}
          />
        </Card>

        {/* 失败 Top5 */}
        <Card style={{ marginBottom: '24px' }}>
          <h2>失败 Top5</h2>
          <Table
            columns={failedTopColumns}
            dataSource={failedTop}
            rowKey={(record) => `${record.project_id}-${record.case_id}`}
            pagination={false}
          />
        </Card>

        {/* 队列状态 */}
        <Row gutter={[16, 16]} style={{ marginBottom: '24px' }}>
          <Col xs={24} sm={12}>
            <Card>
              <h3>队列状态</h3>
              <div style={{ marginTop: '12px' }}>
                <Statistic
                  title="队列长度"
                  value={queueStats?.length || 0}
                />
                <Statistic
                  title="消费速率"
                  value={`${queueStats?.throughput || 0} tasks/min`}
                  style={{ marginTop: '12px' }}
                />
                <Statistic
                  title="队列状态"
                  value={queueStats?.status === 'running' ? '运行中' : '已暂停'}
                  valueStyle={{ color: queueStats?.status === 'running' ? '#52c41a' : '#ff4d4f' }}
                  style={{ marginTop: '12px' }}
                />
              </div>
              <Button
                type="primary"
                block
                style={{ marginTop: '12px' }}
                onClick={() => navigate('/system/workers')}
              >
                查看执行器详情
              </Button>
            </Card>
          </Col>

          {/* Worker 状态 */}
          <Col xs={24} sm={12}>
            <Card>
              <h3>Worker 概览</h3>
              <Table
                columns={workerColumns}
                dataSource={workers.slice(0, 5)}
                rowKey="id"
                pagination={false}
                size="small"
              />
              <Button
                type="link"
                block
                style={{ marginTop: '12px' }}
                onClick={() => navigate('/system/workers')}
              >
                查看所有 Workers →
              </Button>
            </Card>
          </Col>
        </Row>
      </div>
    </Spin>
  )
}
