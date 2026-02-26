import React, { useEffect, useState } from 'react'
import {
  Card,
  Row,
  Col,
  Statistic,
  Table,
  Spin,
  message,
  Tag,
  Space,
  Button,
  Select,
  Empty,
  DatePicker,
  Tabs,
} from 'antd'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  ClockCircleOutlined,
  AlertOutlined,
} from '@ant-design/icons'
import dayjs from 'dayjs'
import { snapshotApi, runApi, dashboardApi } from '../../api'
import { PageSnapshot, Run, RunStatus, RunResult, SnapshotStats, RunStats, ResultStats } from '../../types'

interface ExecutionReportProps {
  onOpenSnapshots?: (snapshotId: string, projectId?: string, url?: string) => void
  onOpenComparison?: (snapshotId: string, projectId?: string, url?: string) => void
}

export const ExecutionReport: React.FC<ExecutionReportProps> = ({ onOpenSnapshots, onOpenComparison }) => {
  const [snapshots, setSnapshots] = useState<PageSnapshot[]>([])
  const [runs, setRuns] = useState<Run[]>([])
  const [snapshotStats, setSnapshotStats] = useState<SnapshotStats | null>(null)
  const [runStats, setRunStats] = useState<RunStats | null>(null)
  const [resultStats, setResultStats] = useState<ResultStats | null>(null)
  const [loading, setLoading] = useState(false)
  const [selectedProject, setSelectedProject] = useState<string>('')
  const [dateRange, setDateRange] = useState<[dayjs.Dayjs, dayjs.Dayjs] | null>(null)

  useEffect(() => {
    loadData()
  }, [selectedProject])

  const loadData = async () => {
    setLoading(true)
    try {
      const [runsRes, runStatsRes, resultStatsRes] = await Promise.all([
        runApi.getAll(selectedProject ? { projectId: selectedProject } : {}),
        dashboardApi.getRunStats(),
        dashboardApi.getResultStats(),
      ])

      setRuns(runsRes.data)
      setRunStats(runStatsRes.data)
      setResultStats(resultStatsRes.data)

      // 如果选中了项目，加载该项目的快照统计
      if (selectedProject) {
        const snapshotRes = await snapshotApi.getProjectStats(selectedProject)
        setSnapshotStats(snapshotRes.data)
      }
    } catch (error) {
      message.error('加载报告数据失败')
    } finally {
      setLoading(false)
    }
  }

  // 运行状态统计表
  const runStatusData = [
    { status: '排队中', count: runStats?.queued || 0, color: 'blue' },
    { status: '运行中', count: runStats?.running || 0, color: 'cyan' },
    { status: '已完成', count: runStats?.done || 0, color: 'green' },
    { status: '出错', count: runStats?.error || 0, color: 'red' },
  ]

  // 运行列表表格列
  const runColumns = [
    {
      title: '运行ID',
      dataIndex: 'id',
      key: 'id',
      width: '15%',
      ellipsis: true,
      render: (id: string) => <code style={{ fontSize: '12px' }}>{id.substring(0, 8)}...</code>,
    },
    {
      title: '测试用例',
      dataIndex: 'caseName',
      key: 'caseName',
      width: '20%',
      ellipsis: true,
    },
    {
      title: '项目',
      dataIndex: 'projectName',
      key: 'projectName',
      width: '15%',
      ellipsis: true,
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: '10%',
      render: (status: RunStatus) => {
        const statusConfig: Record<RunStatus, { color: string; icon: any }> = {
          [RunStatus.QUEUED]: { color: 'blue', icon: <ClockCircleOutlined /> },
          [RunStatus.RUNNING]: { color: 'cyan', icon: <ClockCircleOutlined /> },
          [RunStatus.DONE]: { color: 'green', icon: <CheckCircleOutlined /> },
          [RunStatus.ERROR]: { color: 'red', icon: <AlertOutlined /> },
        }
        const config = statusConfig[status] || { color: 'default', icon: null }
        return (
          <Tag icon={config.icon} color={config.color}>
            {status}
          </Tag>
        )
      },
    },
    {
      title: '结果',
      dataIndex: 'result',
      key: 'result',
      width: '10%',
      render: (result: RunResult | undefined) => {
        if (!result) return '-'
        return (
          <Tag color={result === RunResult.PASS ? 'green' : 'red'}>
            {result}
          </Tag>
        )
      },
    },
    {
      title: '耗时',
      dataIndex: 'durationMs',
      key: 'durationMs',
      width: '10%',
      render: (ms: number | undefined) => {
        if (!ms) return '-'
        return `${(ms / 1000).toFixed(2)}s`
      },
    },
    {
      title: '开始时间',
      dataIndex: 'startedAt',
      key: 'startedAt',
      width: '20%',
      render: (time: string | undefined) => {
        if (!time) return '-'
        return new Date(time).toLocaleString()
      },
    },
  ]

  // 快照统计表
  const snapshotColumns = [
    { title: 'URL', dataIndex: 'url', key: 'url', ellipsis: true, width: '40%' },
    {
      title: '快照数',
      dataIndex: 'snapshotCount',
      key: 'snapshotCount',
      width: '15%',
    },
    {
      title: '最后使用',
      dataIndex: 'lastUsed',
      key: 'lastUsed',
      width: '15%',
      render: (time: string) => new Date(time).toLocaleString(),
    },
    {
      title: '操作',
      key: 'action',
      width: '20%',
      render: (_: any, record: any) => (
        <Space size="small">
          {onOpenSnapshots && (
            <Button
              type="link"
              size="small"
              onClick={async () => {
                try {
                  // 通过 URL 和项目 ID 获取最新的快照
                  const snapshotRes = await snapshotApi.getLatestByUrl(selectedProject, record.url)
                  if (snapshotRes.data?.id) {
                    onOpenSnapshots(snapshotRes.data.id, selectedProject, record.url)
                  } else {
                    message.error('未找到该 URL 对应的快照')
                  }
                } catch (error) {
                  message.error('加载快照失败')
                }
              }}
            >
              查看
            </Button>
          )}
          {onOpenComparison && (
            <Button
              type="link"
              size="small"
              onClick={async () => {
                try {
                  // 为对比功能获取该 URL 的所有版本
                  const versionsRes = await snapshotApi.getVersionsByUrl(selectedProject, record.url)
                  if (versionsRes.data && versionsRes.data.length > 0) {
                    // 获取最新的版本进行对比
                    const latestSnapshot = versionsRes.data[0]
                    onOpenComparison(latestSnapshot.id, selectedProject, record.url)
                  } else {
                    message.error('该 URL 没有足够的快照版本用于对比')
                  }
                } catch (error) {
                  message.error('加载快照版本失败')
                }
              }}
            >
              对比
            </Button>
          )}
        </Space>
      ),
    },
  ]

  if (loading) {
    return <Spin />
  }

  return (
    <div style={{ padding: '20px' }}>
      {/* 筛选器 */}
      <Card style={{ marginBottom: '20px' }}>
        <Row gutter={16}>
          <Col xs={24} sm={12} md={8}>
            <label style={{ display: 'block', marginBottom: '8px' }}>项目</label>
            <Select
              placeholder="选择项目（可选）"
              allowClear
              value={selectedProject || undefined}
              onChange={(val) => setSelectedProject(val || '')}
              style={{ width: '100%' }}
              options={[
                { label: '所有项目', value: '' },
                // 项目列表应该从 projectApi 获取
              ]}
            />
          </Col>
          <Col xs={24} sm={12} md={8}>
            <label style={{ display: 'block', marginBottom: '8px' }}>日期范围</label>
            <DatePicker.RangePicker
              value={dateRange}
              onChange={(dates) => setDateRange(dates as any)}
              style={{ width: '100%' }}
            />
          </Col>
          <Col xs={24} sm={12} md={8}>
            <label style={{ display: 'block', marginBottom: '8px' }}>&nbsp;</label>
            <Button type="primary" onClick={loadData} block>
              查询
            </Button>
          </Col>
        </Row>
      </Card>

      {/* 运行统计 */}
      <Card title="运行统计" style={{ marginBottom: '20px' }}>
        <Row gutter={16}>
          <Col xs={24} sm={12} md={6}>
            <Statistic
              title="总运行数"
              value={runStats?.total || 0}
              prefix={<CheckCircleOutlined />}
            />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Statistic
              title="通过"
              value={resultStats?.pass_count || 0}
              valueStyle={{ color: '#52c41a' }}
              suffix={`(${(resultStats?.pass_rate || 0).toFixed(1)}%)`}
            />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Statistic
              title="失败"
              value={resultStats?.fail_count || 0}
              valueStyle={{ color: '#f5222d' }}
            />
          </Col>
          <Col xs={24} sm={12} md={6}>
            <Statistic
              title="通过率"
              value={(resultStats?.pass_rate || 0).toFixed(1)}
              suffix="%"
              valueStyle={{ color: resultStats && resultStats.pass_rate > 80 ? '#52c41a' : '#faad14' }}
            />
          </Col>
        </Row>

        {/* 运行状态明细 */}
        <div style={{ marginTop: '20px' }}>
          <h4>运行状态分布</h4>
          <Row gutter={16}>
            {runStatusData.map((item) => (
              <Col xs={24} sm={12} md={6} key={item.status}>
                <Card size="small">
                  <Statistic
                    title={item.status}
                    value={item.count}
                    valueStyle={{ color: item.color }}
                  />
                </Card>
              </Col>
            ))}
          </Row>
        </div>
      </Card>

      {/* 快照统计 */}
      {snapshotStats && (
        <Card title="页面快照统计" style={{ marginBottom: '20px' }}>
          <Row gutter={16} style={{ marginBottom: '20px' }}>
            <Col xs={24} sm={12} md={6}>
              <Statistic
                title="总快照数"
                value={snapshotStats.totalSnapshots}
              />
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Statistic
                title="分析成功率"
                value={(snapshotStats.analysisSuccessRate * 100).toFixed(1)}
                suffix="%"
              />
            </Col>
          </Row>

          {snapshotStats.mostUsedUrls && snapshotStats.mostUsedUrls.length > 0 && (
            <div>
              <h4>最常使用的 URL</h4>
              <Table
                columns={snapshotColumns}
                dataSource={snapshotStats.mostUsedUrls}
                rowKey="url"
                pagination={{ pageSize: 10 }}
                size="small"
              />
            </div>
          )}
        </Card>
      )}

      {/* 运行详情 */}
      <Card title={`运行详情 (${runs.length})`}>
        {runs.length > 0 ? (
          <Table
            columns={runColumns}
            dataSource={runs}
            rowKey="id"
            pagination={{ pageSize: 15 }}
            size="small"
            scroll={{ x: 1200 }}
          />
        ) : (
          <Empty description="没有运行数据" />
        )}
      </Card>
    </div>
  )
}
