import React, { useEffect, useState } from 'react'
import {
  Card,
  Tabs,
  Spin,
  message,
  Descriptions,
  Table,
  Tag,
  Space,
  Button,
  Modal,
  Row,
  Col,
  Statistic,
  Empty,
} from 'antd'
import {
  DeleteOutlined,
  ReloadOutlined,
  CopyOutlined,
  DownloadOutlined,
  ArrowLeftOutlined,
} from '@ant-design/icons'
import { snapshotApi } from '../../api'
import { PageSnapshot, SnapshotSummary, InteractiveElement } from '../../types'

export interface SnapshotDetailProps {
  snapshotId: string
  projectId?: string
  onClose?: () => void
  onCompare?: (snapshotId: string, projectId?: string, url?: string) => void
}

export const SnapshotDetail: React.FC<SnapshotDetailProps> = ({
  snapshotId,
  projectId,
  onClose,
  onCompare,
}) => {
  const [snapshot, setSnapshot] = useState<PageSnapshot | null>(null)
  const [summary, setSummary] = useState<SnapshotSummary | null>(null)
  const [consoleLogs, setConsoleLogs] = useState<string[]>([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    loadSnapshot()
  }, [snapshotId])

  const loadSnapshot = async () => {
    if (!snapshotId) return

    setLoading(true)
    try {
      const [snapRes, sumRes, logRes] = await Promise.all([
        snapshotApi.getById(snapshotId),
        snapshotApi.getSummary(snapshotId),
        snapshotApi.getConsoleLogs(snapshotId),
      ])

      setSnapshot(snapRes.data)
      setSummary(sumRes.data)
      setConsoleLogs(logRes.data)
    } catch (error) {
      message.error('加载快照失败')
    } finally {
      setLoading(false)
    }
  }

  const handleDelete = () => {
    Modal.confirm({
      title: '删除快照',
      content: '确定要删除该快照吗？此操作无法撤销。',
      okText: '删除',
      okType: 'danger',
      cancelText: '取消',
      onOk: async () => {
        try {
          await snapshotApi.delete(snapshotId)
          message.success('快照已删除')
          onClose?.()
        } catch (error) {
          message.error('删除快照失败')
        }
      },
    })
  }

  const handleCopySelector = (selector: string) => {
    navigator.clipboard.writeText(selector)
    message.success('选择器已复制')
  }

  if (loading || !snapshot || !summary) {
    return <Spin />
  }

  const elementColumns = [
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
      render: (type: string) => <Tag>{type}</Tag>,
    },
    {
      title: '选择器',
      dataIndex: 'selector',
      key: 'selector',
      ellipsis: true,
      render: (selector: string) => (
        <code style={{ fontSize: '12px' }}>{selector}</code>
      ),
    },
    {
      title: '标签',
      dataIndex: 'label',
      key: 'label',
      render: (label: string) => label || '-',
    },
    {
      title: '可见',
      dataIndex: 'visible',
      key: 'visible',
      render: (visible: boolean) => (
        <Tag color={visible ? 'green' : 'red'}>
          {visible ? '是' : '否'}
        </Tag>
      ),
    },
    {
      title: '操作',
      key: 'action',
      render: (_, record: InteractiveElement) => (
        <Button
          type="text"
          size="small"
          icon={<CopyOutlined />}
          onClick={() => handleCopySelector(record.selector)}
        >
          复制选择器
        </Button>
      ),
    },
  ]

  const formColumns = [
    { title: '表单名称', dataIndex: 'name', key: 'name' },
    {
      title: '字段数',
      dataIndex: 'fieldIds',
      key: 'fieldIds',
      render: (ids: string[]) => ids?.length || 0,
    },
    {
      title: '提交按钮',
      dataIndex: 'submitButton',
      key: 'submitButton',
      render: (btn: string) => btn || '-',
    },
    {
      title: '提交方式',
      dataIndex: 'method',
      key: 'method',
      render: (method: string) => <Tag>{method?.toUpperCase() || 'GET'}</Tag>,
    },
  ]

  const linkColumns = [
    { title: '文本', dataIndex: 'text', key: 'text' },
    {
      title: '链接地址',
      dataIndex: 'href',
      key: 'href',
      ellipsis: true,
      render: (href: string) => (
        <a href={href} target="_blank" rel="noopener noreferrer">
          {href}
        </a>
      ),
    },
  ]

  return (
    <div style={{ padding: '20px' }}>
      <Card
        title={`页面快照 - ${snapshot.title || snapshot.url}`}
        extra={
          <Space>
            <Button
              icon={<ArrowLeftOutlined />}
              onClick={onClose}
            >
              返回列表
            </Button>
            <Button
              type="primary"
              onClick={() => onCompare?.(snapshotId, projectId, snapshot.url)}
            >
              对比版本
            </Button>
            <Button icon={<ReloadOutlined />} onClick={loadSnapshot}>
              刷新
            </Button>
            <Button
              danger
              icon={<DeleteOutlined />}
              onClick={handleDelete}
            >
              删除
            </Button>
          </Space>
        }
      >
        {/* 基本信息 */}
        <Descriptions
          column={2}
          style={{ marginBottom: '30px' }}
          items={[
            { label: 'URL', children: snapshot.url },
            {
              label: '标题',
              children: snapshot.title || '-',
            },
            {
              label: '采集时间',
              children: new Date(snapshot.createdAt).toLocaleString(),
            },
            {
              label: '版本',
              children: snapshot.version,
            },
            {
              label: '元素总数',
              children: snapshot.totalElements || 0,
            },
            {
              label: '使用次数',
              children: snapshot.usedInScripts,
            },
            {
              label: '表单数',
              children: snapshot.formCount || 0,
            },
            {
              label: '链接数',
              children: snapshot.linkCount || 0,
            },
          ]}
        />

        {/* 页面元数据 */}
        {summary.meta && (
          <Card type="inner" title="页面元数据" style={{ marginBottom: '20px' }}>
            <Row gutter={16}>
              <Col xs={24} sm={12} md={6}>
                <Statistic
                  title="脚本数量"
                  value={summary.meta.scripts || 0}
                />
              </Col>
              <Col xs={24} sm={12} md={6}>
                <Statistic
                  title="样式表数量"
                  value={summary.meta.styles || 0}
                />
              </Col>
              <Col xs={24} sm={12} md={6}>
                <Statistic
                  title="是否响应式"
                  value={summary.meta.isResponsive ? '是' : '否'}
                />
              </Col>
              <Col xs={24} sm={12} md={6}>
                <Statistic
                  title="页面语言"
                  value={summary.meta.language || '-'}
                />
              </Col>
            </Row>
          </Card>
        )}

        {/* 标签页 */}
        <Tabs
          defaultActiveKey="elements"
          items={[
            {
              key: 'elements',
              label: `交互元素 (${summary.elements?.length || 0})`,
              children: summary.elements?.length ? (
                <Table
                  columns={elementColumns}
                  dataSource={summary.elements}
                  rowKey="id"
                  pagination={{ pageSize: 10 }}
                  size="small"
                />
              ) : (
                <Empty description="没有交互元素" />
              ),
            },
            {
              key: 'forms',
              label: `表单 (${summary.forms?.length || 0})`,
              children: summary.forms?.length ? (
                <Table
                  columns={formColumns}
                  dataSource={summary.forms}
                  rowKey="id"
                  pagination={{ pageSize: 10 }}
                  size="small"
                />
              ) : (
                <Empty description="没有表单" />
              ),
            },
            {
              key: 'links',
              label: `导航链接 (${summary.links?.length || 0})`,
              children: summary.links?.length ? (
                <Table
                  columns={linkColumns}
                  dataSource={summary.links}
                  rowKey="id"
                  pagination={{ pageSize: 10 }}
                  size="small"
                />
              ) : (
                <Empty description="没有链接" />
              ),
            },
            {
              key: 'logs',
              label: `控制台日志 (${consoleLogs?.length || 0})`,
              children: consoleLogs?.length ? (
                <div style={{
                  backgroundColor: '#f5f5f5',
                  padding: '12px',
                  borderRadius: '4px',
                  maxHeight: '400px',
                  overflowY: 'auto',
                  fontFamily: 'monospace',
                  fontSize: '12px',
                }}>
                  {consoleLogs.map((log, idx) => (
                    <div key={idx} style={{ marginBottom: '8px', wordBreak: 'break-all' }}>
                      {log}
                    </div>
                  ))}
                </div>
              ) : (
                <Empty description="没有控制台日志" />
              ),
            },
          ]}
        />
      </Card>
    </div>
  )
}
