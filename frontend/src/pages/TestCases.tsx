import React, { useEffect, useState } from 'react'
import {
  Card,
  Table,
  Button,
  Space,
  Modal,
  Form,
  Input,
  Select,
  Tag,
  Spin,
  message,
  Tabs,
  Row,
  Col,
  Tooltip,
} from 'antd'
import { PlusOutlined, EditOutlined, DeleteOutlined, PlayCircleOutlined, CopyOutlined } from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import { testCaseApi, runApi, projectApi } from '../api'
import { TestCase, RunResult } from '../types'

// ==================== TestCases 列表页 ====================
export const TestCasesList: React.FC = () => {
  const navigate = useNavigate()
  const [testCases, setTestCases] = useState<TestCase[]>([])
  const [loading, setLoading] = useState(false)
  const [projects, setProjects] = useState<any[]>([])
  const [filter, setFilter] = useState({ projectId: '', tag: '' })

  // 加载用例列表
  const loadTestCases = async () => {
    setLoading(true)
    try {
      const params = {
        ...(filter.projectId && { projectId: filter.projectId }),
        ...(filter.tag && { tag: filter.tag }),
      }
      const res = await testCaseApi.getAll(params)
      setTestCases(res.data)
    } catch (error) {
      message.error('加载用例列表失败')
    } finally {
      setLoading(false)
    }
  }

  // 加载项目列表（用于显示项目名称）
  const loadProjects = async () => {
    try {
      const res = await projectApi.getAll()
      setProjects(res.data)
    } catch (error) {
      // 加载失败不影响主流程
    }
  }

  useEffect(() => {
    loadProjects()
  }, [])

  useEffect(() => {
    loadTestCases()
  }, [filter])

  // 运行用例
  const handleRunTestCase = async (testCaseId: string) => {
    try {
      // 从列表中找到对应的测试用例，获取其 projectId
      const testCase = testCases.find(tc => tc.id === testCaseId)
      if (!testCase || !testCase.projectId) {
        message.error('无法获取用例所属项目，请确保选择了项目')
        return
      }

      const res = await runApi.create({
        testcaseId: testCaseId,
        projectId: testCase.projectId
      })
      message.success(`用例已执行，Run ID: ${res.data.id}`)
      navigate(`/runs/${res.data.id}`)
    } catch (error) {
      message.error('运行用例失败')
    }
  }

  // 复制用例
  const handleDuplicateTestCase = async (testCaseId: string) => {
    try {
      const res = await testCaseApi.duplicate(testCaseId)
      message.success('用例已复制')
      loadTestCases()
    } catch (error) {
      message.error('复制用例失败')
    }
  }

  // 删除用例
  const handleDeleteTestCase = (testCaseId: string) => {
    Modal.confirm({
      title: '确认删除',
      content: '确定要删除此用例吗？',
      onOk: async () => {
        try {
          await testCaseApi.delete(testCaseId)
          message.success('删除用例成功')
          loadTestCases()
        } catch (error) {
          message.error('删除用例失败')
        }
      },
    })
  }

  const columns = [
    {
      title: '用例名称',
      dataIndex: 'name',
      key: 'name',
      render: (text: string, record: TestCase) => (
        <a onClick={() => navigate(`/test-assets/testcases/${record.id}/edit`)}>{text}</a>
      ),
    },
    {
      title: '项目',
      dataIndex: 'projectId',
      key: 'projectId',
      render: (projectId: string) => {
        const project = projects.find((p) => p.id === projectId)
        return project ? project.name : projectId
      },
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
      render: (status: RunResult | undefined) => {
        if (!status) return '未运行'
        return (
          <Tag color={status === RunResult.PASS ? 'green' : 'red'}>
            {status === RunResult.PASS ? '通过' : '失败'}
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
          <Tooltip title="编辑用例">
            <Button
              type="link"
              size="small"
              icon={<EditOutlined />}
              onClick={() => navigate(`/test-assets/testcases/${record.id}/edit`)}
            />
          </Tooltip>
          <Tooltip title="运行用例">
            <Button
              type="link"
              size="small"
              icon={<PlayCircleOutlined />}
              onClick={() => handleRunTestCase(record.id)}
            />
          </Tooltip>
          <Tooltip title="复制用例">
            <Button
              type="link"
              size="small"
              icon={<CopyOutlined />}
              onClick={() => handleDuplicateTestCase(record.id)}
            />
          </Tooltip>
          <Button
            type="link"
            size="small"
            danger
            icon={<DeleteOutlined />}
            onClick={() => handleDeleteTestCase(record.id)}
          />
        </Space>
      ),
    },
  ]

  return (
    <div>
      <div style={{ marginBottom: '24px', display: 'flex', justifyContent: 'space-between' }}>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => navigate('/test-assets/testcases/create')}>
          新建用例
        </Button>
      </div>

      <Card style={{ marginBottom: '16px' }}>
        <Row gutter={16}>
          <Col xs={24} sm={12}>
            <Input.Search
              placeholder="搜索用例名称"
              onSearch={(value) => setFilter({ ...filter, tag: value })}
            />
          </Col>
        </Row>
      </Card>

      <Card>
        <Table columns={columns} dataSource={testCases} rowKey="id" loading={loading} />
      </Card>
    </div>
  )
}

// ==================== TestCases 编辑页 ====================
export const TestCaseEdit: React.FC = () => {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [testCase, setTestCase] = useState<TestCase | null>(null)
  const [loading, setLoading] = useState(false)
  const [form] = Form.useForm()
  const [dslContent, setDslContent] = useState('')
  const [dslErrors, setDslErrors] = useState<string[]>([])

  useEffect(() => {
    if (id && id !== 'create') {
      loadTestCase(id)
    }
  }, [id])

  const loadTestCase = async (testCaseId: string) => {
    setLoading(true)
    try {
      const res = await testCaseApi.getById(testCaseId)
      setTestCase(res.data)
      setDslContent(res.data.dslJson)
      form.setFieldsValue({
        name: res.data.name,
        tags: res.data.tags,
      })
    } catch (error) {
      message.error('加载用例失败')
      navigate('/test-assets/testcases')
    } finally {
      setLoading(false)
    }
  }

  // 验证 DSL
  const validateDsl = async () => {
    try {
      const res = await testCaseApi.validate(dslContent)
      if (res.data.valid) {
        message.success('DSL 验证成功')
        setDslErrors([])
      } else {
        setDslErrors(res.data.errors || [])
        message.error(`DSL 验证失败：${res.data.errors?.join(', ')}`)
      }
    } catch (error) {
      message.error('DSL 验证失败')
    }
  }

  // 格式化 DSL
  const formatDsl = () => {
    try {
      const parsed = JSON.parse(dslContent)
      const formatted = JSON.stringify(parsed, null, 2)
      setDslContent(formatted)
      message.success('已格式化')
    } catch (error) {
      message.error('DSL JSON 格式无效')
    }
  }

  // 保存用例
  const handleSaveTestCase = async (values: any) => {
    try {
      // 验证 DSL
      await validateDsl()

      const data = {
        ...values,
        dslJson: dslContent,
      }

      if (testCase) {
        await testCaseApi.update(testCase.id, data)
        message.success('更新用例成功')
      } else {
        await testCaseApi.create(data)
        message.success('创建用例成功')
      }

      navigate('/test-assets/testcases')
    } catch (error) {
      message.error('保存用例失败')
    }
  }

  return (
    <div>
      <Button onClick={() => navigate('/test-assets/testcases')} style={{ marginBottom: '16px' }}>
        ← 返回用例列表
      </Button>

      <Card>
        <Form form={form} layout="vertical" onFinish={handleSaveTestCase}>
          <Row gutter={16}>
            <Col xs={24} sm={12}>
              <Form.Item
                label="用例名称"
                name="name"
                rules={[{ required: true, message: '请输入用例名称' }]}
              >
                <Input placeholder="例如：登录烟雾测试" />
              </Form.Item>
            </Col>
            <Col xs={24} sm={12}>
              <Form.Item label="标签（逗号分隔）" name="tags">
                <Input placeholder="例如：smoke,auth" />
              </Form.Item>
            </Col>
          </Row>

          <div style={{ marginBottom: '16px' }}>
            <h3>Test DSL (JSON)</h3>
            <Space style={{ marginBottom: '12px' }}>
              <Button onClick={formatDsl}>格式化</Button>
              <Button onClick={validateDsl}>验证 DSL</Button>
            </Space>

            {dslErrors.length > 0 && (
              <div style={{ background: '#fff2e8', padding: '12px', marginBottom: '12px', borderRadius: '4px' }}>
                {dslErrors.map((error, idx) => (
                  <div key={idx} style={{ color: '#ff4d4f', marginBottom: '4px' }}>
                    • {error}
                  </div>
                ))}
              </div>
            )}

            <textarea
              value={dslContent}
              onChange={(e) => setDslContent(e.target.value)}
              style={{
                width: '100%',
                height: '400px',
                padding: '12px',
                fontSize: '12px',
                fontFamily: 'monospace',
                border: '1px solid #d9d9d9',
                borderRadius: '4px',
              }}
              placeholder={'输入 Test DSL JSON，支持两种格式：\n\n格式1:\n{\n  "steps": [\n    { "id": "s1", "type": "ui.goto", "parameters": { "url": "https://example.com" } },\n    { "id": "s2", "type": "ui.click", "parameters": { "selector": "id=login-btn" } }\n  ]\n}\n\n格式2:\n{\n  "meta": { "name": "Login Test" },\n  "steps": [\n    { "id": "s1", "type": "ui.goto", "params": { "url": "https://example.com" } }\n  ]\n}'}
            />
          </div>

          <Form.Item>
            <Space>
              <Button type="primary" htmlType="submit">
                保存用例
              </Button>
              <Button onClick={() => navigate('/test-assets/testcases')}>取消</Button>
            </Space>
          </Form.Item>
        </Form>
      </Card>
    </div>
  )
}
