import React, { useEffect, useState } from 'react'
import {
  Card,
  Table,
  Button,
  Space,
  Modal,
  Form,
  Input,
  Tag,
  Spin,
  message,
  Tabs,
  Select,
  InputNumber,
} from 'antd'
import { PlusOutlined, EditOutlined, DeleteOutlined, CopyOutlined } from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import { projectApi } from '../api'
import { Project, ProjectBudgets } from '../types'

// ==================== Projects 列表页 ====================
export const ProjectsList: React.FC = () => {
  const navigate = useNavigate()
  const [projects, setProjects] = useState<Project[]>([])
  const [loading, setLoading] = useState(false)
  const [modalVisible, setModalVisible] = useState(false)
  const [editingProject, setEditingProject] = useState<Project | null>(null)
  const [form] = Form.useForm()

  // 加载项目列表
  const loadProjects = async () => {
    setLoading(true)
    try {
      const res = await projectApi.getAll()
      setProjects(res.data)
    } catch (error) {
      message.error('加载项目列表失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    loadProjects()
  }, [])

  // 打开新增/编辑模态框
  const openModal = (project?: Project) => {
    if (project) {
      setEditingProject(project)
      // 将 allowedDomains 从数组转换为逗号分隔字符串供编辑
      const formValues = {
        ...project,
        allowedDomains: Array.isArray(project.allowedDomains)
          ? project.allowedDomains.join(', ')
          : project.allowedDomains
      }
      form.setFieldsValue(formValues)
    } else {
      setEditingProject(null)
      form.resetFields()
    }
    setModalVisible(true)
  }

  // 保存项目
  const handleSaveProject = async (values: any) => {
    try {
      // 将 allowedDomains 从逗号分隔字符串转换为数组
      if (values.allowedDomains) {
        if (typeof values.allowedDomains === 'string') {
          values.allowedDomains = values.allowedDomains
            .split(',')
            .map((domain: string) => domain.trim())
            .filter((domain: string) => domain.length > 0)
        } else if (Array.isArray(values.allowedDomains)) {
          values.allowedDomains = values.allowedDomains
            .map((domain: string) => typeof domain === 'string' ? domain.trim() : domain)
            .filter((domain: string) => domain && domain.length > 0)
        }
      }

      if (!Array.isArray(values.allowedDomains) || values.allowedDomains.length === 0) {
        message.error('至少需要配置一个允许的域名')
        return
      }

      if (editingProject) {
        await projectApi.update(editingProject.id, values)
        message.success('更新项目成功')
      } else {
        await projectApi.create(values)
        message.success('创建项目成功')
      }
      setModalVisible(false)
      loadProjects()
    } catch (error) {
      console.error('Save error:', error)
      message.error('保存项目失败')
    }
  }

  // 删除项目
  const handleDeleteProject = (projectId: string) => {
    Modal.confirm({
      title: '确认删除',
      content: '确定要删除此项目吗？',
      okText: '确定',
      cancelText: '取消',
      onOk: async () => {
        try {
          await projectApi.delete(projectId)
          message.success('删除项目成功')
          loadProjects()
        } catch (error) {
          message.error('删除项目失败')
        }
      },
    })
  }

  // 测试连通性
  const handleTestConnectivity = async (projectId: string) => {
    try {
      await projectApi.testConnectivity(projectId)
      message.success('连接测试成功')
    } catch (error) {
      message.error('连接测试失败')
    }
  }

  const columns = [
    {
      title: '项目名称',
      dataIndex: 'name',
      key: 'name',
      render: (text: string, record: Project) => (
        <a onClick={() => navigate(`/projects/${record.id}`)}>{text}</a>
      ),
    },
    {
      title: 'Base URL',
      dataIndex: 'baseUrl',
      key: 'baseUrl',
    },
    {
      title: '允许域名',
      dataIndex: 'allowedDomains',
      key: 'allowedDomains',
      render: (domains: string[]) => `${domains?.length || 0} 个域名`,
    },
    {
      title: '环境',
      dataIndex: 'environment',
      key: 'environment',
      render: (env: string) => (
        <Tag color={env === 'prod' ? 'red' : env === 'stage' ? 'orange' : 'blue'}>
          {env || 'test'}
        </Tag>
      ),
    },
    {
      title: '更新时间',
      dataIndex: 'updatedAt',
      key: 'updatedAt',
    },
    {
      title: '操作',
      key: 'action',
      render: (_: any, record: Project) => (
        <Space>
          <Button type="link" size="small" icon={<EditOutlined />} onClick={() => openModal(record)}>
            编辑
          </Button>
          <Button type="link" size="small" onClick={() => handleTestConnectivity(record.id)}>
            测试连接
          </Button>
          <Button
            type="link"
            size="small"
            onClick={() => navigate(`/projects/${record.id}`)}
          >
            详情
          </Button>
          <Button
            type="link"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={() => handleDeleteProject(record.id)}
          >
            删除
          </Button>
        </Space>
      ),
    },
  ]

  return (
    <div>
      <div style={{ marginBottom: '24px' }}>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => openModal()}>
          新建项目
        </Button>
      </div>

      <Card>
        <Table columns={columns} dataSource={projects} rowKey="id" loading={loading} />
      </Card>

      {/* 新增/编辑项目模态框 */}
      <Modal
        title={editingProject ? '编辑项目' : '新建项目'}
        open={modalVisible}
        onCancel={() => setModalVisible(false)}
        onOk={() => form.submit()}
      >
        <Form form={form} layout="vertical" onFinish={handleSaveProject}>
          <Form.Item
            label="项目名称"
            name="name"
            rules={[{ required: true, message: '请输入项目名称' }]}
          >
            <Input placeholder="例如：电商平台登录测试" />
          </Form.Item>

          <Form.Item
            label="Base URL"
            name="baseUrl"
            rules={[
              { required: true, message: '请输入 Base URL' },
              { type: 'url', message: '请输入有效的 URL' },
            ]}
          >
            <Input placeholder="例如：https://example.com" />
          </Form.Item>

          <Form.Item
            label="环境"
            name="environment"
            initialValue="test"
          >
            <Select options={[
              { label: 'Test', value: 'test' },
              { label: 'Stage', value: 'stage' },
              { label: 'Prod', value: 'prod' },
            ]} />
          </Form.Item>

          <Form.Item
            label="允许域名（逗号分隔）"
            name="allowedDomains"
            rules={[{ required: true, message: '请输入至少一个允许的域名' }]}
          >
            <Input placeholder="例如：example.com,api.example.com" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}

// ==================== Projects 详情页 ====================
export const ProjectDetail: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [project, setProject] = useState<Project | null>(null)
  const [loading, setLoading] = useState(false)
  const [form] = Form.useForm()

  useEffect(() => {
    if (id) {
      loadProject(id)
    }
  }, [id])

  const loadProject = async (projectId: string) => {
    setLoading(true)
    try {
      const res = await projectApi.getById(projectId)
      setProject(res.data)

      // 将 allowedDomains 从数组转换为字符串供 TextArea 显示
      const formValues = {
        ...res.data,
        allowedDomains: Array.isArray(res.data.allowedDomains)
          ? res.data.allowedDomains.join('\n')
          : res.data.allowedDomains
      }
      form.setFieldsValue(formValues)
    } catch (error) {
      message.error('加载项目详情失败')
      navigate('/projects')
    } finally {
      setLoading(false)
    }
  }

  const handleSaveSettings = async (values: any) => {
    try {
      // 将 allowedDomains 从字符串转换为数组（支持逗号分隔或换行分隔）
      if (values.allowedDomains) {
        if (typeof values.allowedDomains === 'string') {
          // 字符串格式：拆分并清理
          values.allowedDomains = values.allowedDomains
            .split(/[,\n]/)
            .map((domain: string) => domain.trim())
            .filter((domain: string) => domain.length > 0)
        } else if (Array.isArray(values.allowedDomains)) {
          // 已经是数组，保持不变
          values.allowedDomains = values.allowedDomains
            .map((domain: string) => typeof domain === 'string' ? domain.trim() : domain)
            .filter((domain: string) => domain && domain.length > 0)
        }
      }

      if (!Array.isArray(values.allowedDomains) || values.allowedDomains.length === 0) {
        message.error('至少需要配置一个允许的域名')
        return
      }

      if (id) {
        await projectApi.update(id, values)
        message.success('保存设置成功')
        loadProject(id)
      }
    } catch (error) {
      console.error('Save error:', error)
      message.error('保存设置失败')
    }
  }

  if (loading || !project) {
    return <Spin />
  }

  return (
    <div>
      <Button onClick={() => navigate('/projects')} style={{ marginBottom: '16px' }}>
        ← 返回项目列表
      </Button>

      <Card title={project.name}>
        <Tabs
          items={[
            {
              key: 'settings',
              label: '设置',
              children: (
                <Form
                  form={form}
                  layout="vertical"
                  onFinish={handleSaveSettings}
                >
                  <Form.Item label="项目名称" name="name">
                    <Input />
                  </Form.Item>

                  <Form.Item label="Base URL" name="baseUrl">
                    <Input />
                  </Form.Item>

                  <Form.Item label="环境" name="environment">
                    <Select
                      options={[
                        { label: 'Test', value: 'test' },
                        { label: 'Stage', value: 'stage' },
                        { label: 'Prod', value: 'prod' },
                      ]}
                    />
                  </Form.Item>

                  <Form.Item label="允许域名" name="allowedDomains">
                    <Input.TextArea rows={4} />
                  </Form.Item>

                  <h3>默认预算配置</h3>
                  <Form.Item label="最大步骤数" name={['budgets', 'max_steps']}>
                    <InputNumber min={1} />
                  </Form.Item>

                  <Form.Item label="最大执行时间（秒）" name={['budgets', 'max_time_sec']}>
                    <InputNumber min={1} />
                  </Form.Item>

                  <Form.Item label="最大 API 调用数" name={['budgets', 'max_api_calls']}>
                    <InputNumber min={1} />
                  </Form.Item>

                  <Form.Item label="最大并发数" name={['budgets', 'max_concurrent']}>
                    <InputNumber min={1} />
                  </Form.Item>

                  <Button type="primary" htmlType="submit">
                    保存设置
                  </Button>
                </Form>
              ),
            },
            {
              key: 'auth',
              label: '认证策略',
              children: (
                <div>
                  <p>认证策略功能 - 开发中</p>
                </div>
              ),
            },
            {
              key: 'data',
              label: '测试数据',
              children: (
                <div>
                  <p>测试数据工厂功能 - 开发中</p>
                </div>
              ),
            },
          ]}
        />
      </Card>
    </div>
  )
}
