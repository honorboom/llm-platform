import React, { useEffect, useState } from 'react'
import {
  Card,
  Row,
  Col,
  Select,
  Button,
  Spin,
  message,
  Descriptions,
  Table,
  Tag,
  Divider,
  Empty,
  Badge,
  Space,
} from 'antd'
import { snapshotApi } from '../../api'
import { PageSnapshot } from '../../types'

export interface SnapshotCompareProps {
  projectId?: string
  url?: string
  snapshotId1?: string
  snapshotId2?: string
}

export const SnapshotCompare: React.FC<SnapshotCompareProps> = ({
  projectId,
  url,
  snapshotId1,
  snapshotId2: initialSnapshotId2,
}) => {
  const [versions, setVersions] = useState<PageSnapshot[]>([])
  const [selectedId1, setSelectedId1] = useState(snapshotId1)
  const [selectedId2, setSelectedId2] = useState(initialSnapshotId2)
  const [snapshot1, setSnapshot1] = useState<PageSnapshot | null>(null)
  const [snapshot2, setSnapshot2] = useState<PageSnapshot | null>(null)
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    loadVersions()
  }, [projectId, url])

  useEffect(() => {
    if (selectedId1 && selectedId2) {
      loadSnapshots()
    }
  }, [selectedId1, selectedId2])

  const loadVersions = async () => {
    if (!projectId || !url) return

    setLoading(true)
    try {
      const res = await snapshotApi.getVersionsByUrl(projectId, url)
      setVersions(res.data)

      if (res.data.length >= 2) {
        setSelectedId1(res.data[0].id)
        setSelectedId2(res.data[1].id)
      }
    } catch (error) {
      message.error('加载快照版本失败')
    } finally {
      setLoading(false)
    }
  }

  const loadSnapshots = async () => {
    if (!selectedId1 || !selectedId2) return

    setLoading(true)
    try {
      const [res1, res2] = await Promise.all([
        snapshotApi.getById(selectedId1),
        snapshotApi.getById(selectedId2),
      ])
      setSnapshot1(res1.data)
      setSnapshot2(res2.data)
    } catch (error) {
      message.error('加载快照失败')
    } finally {
      setLoading(false)
    }
  }

  // 如果没有传入 projectId 和 url，显示提示信息
  if (!projectId || !url) {
    return (
      <div style={{ padding: '20px' }}>
        <Empty description="请先从测试报告中选择要对比的快照" />
      </div>
    )
  }

  if (loading || !snapshot1 || !snapshot2) {
    return <Spin />
  }

  // 对比表格数据
  const comparisonData = [
    {
      metric: '采集时间',
      value1: new Date(snapshot1.createdAt).toLocaleString(),
      value2: new Date(snapshot2.createdAt).toLocaleString(),
    },
    {
      metric: '版本',
      value1: snapshot1.version,
      value2: snapshot2.version,
    },
    {
      metric: '元素总数',
      value1: snapshot1.totalElements || 0,
      value2: snapshot2.totalElements || 0,
    },
    {
      metric: '表单数',
      value1: snapshot1.formCount || 0,
      value2: snapshot2.formCount || 0,
    },
    {
      metric: '链接数',
      value1: snapshot1.linkCount || 0,
      value2: snapshot2.linkCount || 0,
    },
    {
      metric: '使用次数',
      value1: snapshot1.usedInScripts,
      value2: snapshot2.usedInScripts,
    },
  ]

  const comparisonColumns = [
    { title: '指标', dataIndex: 'metric', key: 'metric', width: '30%' },
    {
      title: `快照 1 (v${snapshot1.version})`,
      dataIndex: 'value1',
      key: 'value1',
      width: '35%',
      render: (value: any, record: any) => {
        const isDifferent = String(record.value1) !== String(record.value2)
        return (
          <span style={{ backgroundColor: isDifferent ? '#fff7e6' : 'transparent' }}>
            {value}
          </span>
        )
      },
    },
    {
      title: `快照 2 (v${snapshot2.version})`,
      dataIndex: 'value2',
      key: 'value2',
      width: '35%',
      render: (value: any, record: any) => {
        const isDifferent = String(record.value1) !== String(record.value2)
        return (
          <span style={{ backgroundColor: isDifferent ? '#fff7e6' : 'transparent' }}>
            {value}
          </span>
        )
      },
    },
  ]

  const calculateDiff = (num1: number, num2: number) => {
    const diff = num2 - num1
    if (diff === 0) return { text: '无变化', color: 'default' }
    if (diff > 0) return { text: `增加 ${diff}`, color: 'red' }
    return { text: `减少 ${Math.abs(diff)}`, color: 'green' }
  }

  return (
    <div style={{ padding: '20px' }}>
      <Card title="快照版本对比">
        {/* 选择器 */}
        <Row gutter={16} style={{ marginBottom: '20px' }}>
          <Col xs={24} sm={12}>
            <label style={{ display: 'block', marginBottom: '8px', fontWeight: 'bold' }}>
              快照 1
            </label>
            <Select
              value={selectedId1}
              onChange={setSelectedId1}
              style={{ width: '100%' }}
              options={versions.map((v) => ({
                label: `v${v.version} - ${new Date(v.createdAt).toLocaleString()}`,
                value: v.id,
              }))}
            />
          </Col>
          <Col xs={24} sm={12}>
            <label style={{ display: 'block', marginBottom: '8px', fontWeight: 'bold' }}>
              快照 2
            </label>
            <Select
              value={selectedId2}
              onChange={setSelectedId2}
              style={{ width: '100%' }}
              options={versions.map((v) => ({
                label: `v${v.version} - ${new Date(v.createdAt).toLocaleString()}`,
                value: v.id,
              }))}
            />
          </Col>
        </Row>

        <Divider />

        {/* 对比统计 */}
        <div style={{ marginBottom: '30px' }}>
          <h3>变化摘要</h3>
          <Row gutter={16}>
            <Col xs={24} sm={12} md={6}>
              <Card size="small">
                <Badge
                  color={calculateDiff(snapshot1.totalElements || 0, snapshot2.totalElements || 0).color}
                  text={
                    <>
                      <strong>元素</strong>: {calculateDiff(snapshot1.totalElements || 0, snapshot2.totalElements || 0).text}
                    </>
                  }
                />
              </Card>
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Card size="small">
                <Badge
                  color={calculateDiff(snapshot1.formCount || 0, snapshot2.formCount || 0).color}
                  text={
                    <>
                      <strong>表单</strong>: {calculateDiff(snapshot1.formCount || 0, snapshot2.formCount || 0).text}
                    </>
                  }
                />
              </Card>
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Card size="small">
                <Badge
                  color={calculateDiff(snapshot1.linkCount || 0, snapshot2.linkCount || 0).color}
                  text={
                    <>
                      <strong>链接</strong>: {calculateDiff(snapshot1.linkCount || 0, snapshot2.linkCount || 0).text}
                    </>
                  }
                />
              </Card>
            </Col>
            <Col xs={24} sm={12} md={6}>
              <Card size="small">
                <Badge
                  color={calculateDiff(snapshot1.usedInScripts, snapshot2.usedInScripts).color}
                  text={
                    <>
                      <strong>使用次数</strong>: {calculateDiff(snapshot1.usedInScripts, snapshot2.usedInScripts).text}
                    </>
                  }
                />
              </Card>
            </Col>
          </Row>
        </div>

        {/* 详细对比表 */}
        <div>
          <h3>详细对比</h3>
          <Table
            columns={comparisonColumns}
            dataSource={comparisonData}
            rowKey="metric"
            pagination={false}
            size="small"
            bordered
          />
        </div>

        {/* 基本信息 */}
        <Divider />
        <Row gutter={16}>
          <Col xs={24} sm={12}>
            <Card type="inner" title={`快照 1 (v${snapshot1.version})`} size="small">
              <Descriptions column={1} size="small">
                <Descriptions.Item label="采集时间">
                  {new Date(snapshot1.createdAt).toLocaleString()}
                </Descriptions.Item>
                <Descriptions.Item label="标题">
                  {snapshot1.title || '-'}
                </Descriptions.Item>
                <Descriptions.Item label="状态">
                  <Tag color={snapshot1.analysisStatus === 'completed' ? 'green' : 'orange'}>
                    {snapshot1.analysisStatus}
                  </Tag>
                </Descriptions.Item>
              </Descriptions>
            </Card>
          </Col>
          <Col xs={24} sm={12}>
            <Card type="inner" title={`快照 2 (v${snapshot2.version})`} size="small">
              <Descriptions column={1} size="small">
                <Descriptions.Item label="采集时间">
                  {new Date(snapshot2.createdAt).toLocaleString()}
                </Descriptions.Item>
                <Descriptions.Item label="标题">
                  {snapshot2.title || '-'}
                </Descriptions.Item>
                <Descriptions.Item label="状态">
                  <Tag color={snapshot2.analysisStatus === 'completed' ? 'green' : 'orange'}>
                    {snapshot2.analysisStatus}
                  </Tag>
                </Descriptions.Item>
              </Descriptions>
            </Card>
          </Col>
        </Row>
      </Card>
    </div>
  )
}
