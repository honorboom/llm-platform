import React, { useEffect, useState } from 'react'
import { Table, Button, Modal, Form, Input, Space, message, Tag, Drawer, List } from 'antd'
import { DeleteOutlined, MessageOutlined, PlusOutlined } from '@ant-design/icons'

interface ChatSession {
  id: string
  projectId: string
  title: string
  description?: string
  messageCount: number
  lastMessageAt: string
  createdAt: string
}

interface ChatMessage {
  id: string
  sessionId: string
  role: 'user' | 'assistant'
  content: string
  dslJson?: string
  runId?: string
  testcaseId?: string
  createdAt: string
}

interface ChatTabProps {
  projectId: string
}

export const ChatTab: React.FC<ChatTabProps> = ({ projectId }) => {
  const [sessions, setSessions] = useState<ChatSession[]>([])
  const [loading, setLoading] = useState(false)
  const [isModalVisible, setIsModalVisible] = useState(false)
  const [selectedSession, setSelectedSession] = useState<ChatSession | null>(null)
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [drawerVisible, setDrawerVisible] = useState(false)
  const [form] = Form.useForm()

  // 加载会话列表
  const loadSessions = async () => {
    setLoading(true)
    try {
      const response = await fetch(`/api/chat/sessions?projectId=${projectId}`)
      const data = await response.json()
      setSessions(data)
    } catch (error) {
      message.error('加载对话会话失败')
    } finally {
      setLoading(false)
    }
  }

  // 加载会话的消息
  const loadMessages = async (sessionId: string) => {
    try {
      const response = await fetch(`/api/chat/sessions/${sessionId}/messages`)
      const data = await response.json()
      setMessages(data)
    } catch (error) {
      message.error('加载消息失败')
    }
  }

  // 查看会话详情
  const handleViewSession = async (session: ChatSession) => {
    setSelectedSession(session)
    await loadMessages(session.id)
    setDrawerVisible(true)
  }

  // 创建新会话
  const handleCreateSession = async (values: any) => {
    try {
      const response = await fetch('/api/chat/sessions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          projectId,
          title: values.title,
          description: values.description
        })
      })

      if (response.ok) {
        message.success('对话会话已创建')
        setIsModalVisible(false)
        form.resetFields()
        loadSessions()
      }
    } catch (error) {
      message.error('创建会话失败')
    }
  }

  // 删除会话
  const handleDeleteSession = async (sessionId: string) => {
    Modal.confirm({
      title: '确认删除',
      content: '删除会话将同时删除所有相关的消息，此操作不可恢复',
      okText: '确认',
      cancelText: '取消',
      okButtonProps: { danger: true },
      onOk: async () => {
        try {
          const response = await fetch(`/api/chat/sessions/${sessionId}`, {
            method: 'DELETE'
          })

          if (response.ok) {
            message.success('对话会话已删除')
            loadSessions()
            if (selectedSession?.id === sessionId) {
              setDrawerVisible(false)
            }
          }
        } catch (error) {
          message.error('删除会话失败')
        }
      }
    })
  }

  // 删除单条消息
  const handleDeleteMessage = async (messageId: string) => {
    Modal.confirm({
      title: '确认删除',
      content: '确定要删除这条消息吗？',
      okText: '确认',
      cancelText: '取消',
      okButtonProps: { danger: true },
      onOk: async () => {
        try {
          const response = await fetch(`/api/chat/messages/${messageId}`, {
            method: 'DELETE'
          })

          if (response.ok) {
            message.success('消息已删除')
            if (selectedSession) {
              loadMessages(selectedSession.id)
            }
          }
        } catch (error) {
          message.error('删除消息失败')
        }
      }
    })
  }

  useEffect(() => {
    loadSessions()
  }, [projectId])

  const columns = [
    {
      title: '标题',
      dataIndex: 'title',
      key: 'title'
    },
    {
      title: '描述',
      dataIndex: 'description',
      key: 'description',
      ellipsis: true
    },
    {
      title: '消息数',
      dataIndex: 'messageCount',
      key: 'messageCount',
      width: 100
    },
    {
      title: '最后消息时间',
      dataIndex: 'lastMessageAt',
      key: 'lastMessageAt',
      render: (text: string) => text ? new Date(text).toLocaleString() : '-',
      width: 180
    },
    {
      title: '操作',
      key: 'action',
      width: 200,
      render: (_: any, record: ChatSession) => (
        <Space>
          <Button
            type="primary"
            size="small"
            icon={<MessageOutlined />}
            onClick={() => handleViewSession(record)}
          >
            查看
          </Button>
          <Button
            danger
            size="small"
            icon={<DeleteOutlined />}
            onClick={() => handleDeleteSession(record.id)}
          >
            删除
          </Button>
        </Space>
      )
    }
  ]

  return (
    <>
      <div style={{ marginBottom: 16 }}>
        <Button
          type="primary"
          icon={<PlusOutlined />}
          onClick={() => setIsModalVisible(true)}
        >
          新建对话
        </Button>
      </div>

      <Table
        dataSource={sessions}
        columns={columns}
        loading={loading}
        rowKey="id"
        pagination={{ pageSize: 10 }}
      />

      {/* 创建会话模态框 */}
      <Modal
        title="新建对话会话"
        visible={isModalVisible}
        onOk={() => form.submit()}
        onCancel={() => {
          setIsModalVisible(false)
          form.resetFields()
        }}
      >
        <Form form={form} onFinish={handleCreateSession}>
          <Form.Item
            label="标题"
            name="title"
            rules={[{ required: true, message: '请输入标题' }]}
          >
            <Input placeholder="例如：登录流程测试" />
          </Form.Item>
          <Form.Item label="描述" name="description">
            <Input.TextArea rows={3} placeholder="对话的描述信息（可选）" />
          </Form.Item>
        </Form>
      </Modal>

      {/* 查看会话详情抽屉 */}
      <Drawer
        title={selectedSession?.title}
        placement="right"
        onClose={() => setDrawerVisible(false)}
        visible={drawerVisible}
        width={800}
      >
        {selectedSession && (
          <div>
            <div style={{ marginBottom: 16 }}>
              <p><strong>创建时间：</strong> {new Date(selectedSession.createdAt).toLocaleString()}</p>
              <p><strong>消息总数：</strong> {selectedSession.messageCount}</p>
            </div>

            <div style={{ marginBottom: 16 }}>
              <h4>消息记录</h4>
              <List
                dataSource={messages}
                renderItem={(msg: ChatMessage) => (
                  <List.Item
                    extra={
                      <Button
                        danger
                        size="small"
                        icon={<DeleteOutlined />}
                        onClick={() => handleDeleteMessage(msg.id)}
                      >
                        删除
                      </Button>
                    }
                  >
                    <List.Item.Meta
                      title={
                        <span>
                          <Tag color={msg.role === 'user' ? 'blue' : 'green'}>
                            {msg.role === 'user' ? '用户' : 'AI助手'}
                          </Tag>
                          {new Date(msg.createdAt).toLocaleString()}
                        </span>
                      }
                      description={
                        <div>
                          <p>{msg.content}</p>
                          {msg.dslJson && (
                            <details style={{ marginTop: 8 }}>
                              <summary>查看生成的 DSL</summary>
                              <pre style={{
                                backgroundColor: '#f5f5f5',
                                padding: 8,
                                borderRadius: 4,
                                overflow: 'auto'
                              }}>
                                {JSON.stringify(JSON.parse(msg.dslJson), null, 2)}
                              </pre>
                            </details>
                          )}
                          {msg.runId && <Tag color="cyan">运行 ID: {msg.runId}</Tag>}
                          {msg.testcaseId && <Tag color="magenta">测试用例 ID: {msg.testcaseId}</Tag>}
                        </div>
                      }
                    />
                  </List.Item>
                )}
              />
            </div>
          </div>
        )}
      </Drawer>
    </>
  )
}

export default ChatTab
