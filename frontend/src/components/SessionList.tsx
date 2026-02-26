import React, { useState } from 'react'
import { List, Button, Space, Drawer, Empty, Input, Popconfirm } from 'antd'
import { DeleteOutlined, EditOutlined, PlusOutlined } from '@ant-design/icons'
import { ChatSession } from '../types/index.ts'
import './SessionList.css'

interface SessionListProps {
  sessions: ChatSession[]
  activeSessionId?: string
  onSelectSession: (sessionId: string) => void
  onCreateSession: () => void
  onDeleteSession: (sessionId: string) => void
  onRenameSession: (sessionId: string, newTitle: string) => void
  collapsed?: boolean
}

export const SessionList: React.FC<SessionListProps> = ({
  sessions,
  activeSessionId,
  onSelectSession,
  onCreateSession,
  onDeleteSession,
  onRenameSession,
  collapsed = false,
}) => {
  const [editingId, setEditingId] = useState<string | null>(null)
  const [editTitle, setEditTitle] = useState('')

  const startEdit = (session: ChatSession) => {
    setEditingId(session.id)
    setEditTitle(session.title)
  }

  const finishEdit = (sessionId: string) => {
    if (editTitle.trim()) {
      onRenameSession(sessionId, editTitle)
    }
    setEditingId(null)
  }

  if (collapsed) {
    return (
      <div className="session-list-collapsed">
        <Button
          type="primary"
          block
          icon={<PlusOutlined />}
          onClick={onCreateSession}
          title="新对话"
        />
      </div>
    )
  }

  return (
    <div className="session-list">
      <div className="session-list-header">
        <h3>聊天历史</h3>
        <Button type="primary" size="small" icon={<PlusOutlined />} onClick={onCreateSession}>
          新对话
        </Button>
      </div>

      <div className="session-list-content">
        {sessions.length === 0 ? (
          <Empty description="没有对话记录" />
        ) : (
          <List
            dataSource={sessions}
            renderItem={(session) => (
              <List.Item
                className={`session-item ${activeSessionId === session.id ? 'active' : ''}`}
                onClick={() => onSelectSession(session.id)}
              >
                {editingId === session.id ? (
                  <div className="session-edit" onClick={(e) => e.stopPropagation()}>
                    <Input
                      autoFocus
                      value={editTitle}
                      onChange={(e) => setEditTitle(e.target.value)}
                      onBlur={() => finishEdit(session.id)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') {
                          finishEdit(session.id)
                        } else if (e.key === 'Escape') {
                          setEditingId(null)
                        }
                      }}
                      size="small"
                    />
                  </div>
                ) : (
                  <div className="session-title-wrapper">
                    <span className="session-title">{session.title}</span>
                    <Space
                      size={4}
                      className="session-actions"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <Button
                        type="text"
                        size="small"
                        icon={<EditOutlined />}
                        onClick={() => startEdit(session)}
                      />
                      <Popconfirm
                        title="删除对话"
                        description="确定要删除这个对话吗？"
                        onConfirm={() => onDeleteSession(session.id)}
                        okText="删除"
                        cancelText="取消"
                      >
                        <Button type="text" size="small" icon={<DeleteOutlined />} danger />
                      </Popconfirm>
                    </Space>
                  </div>
                )}
              </List.Item>
            )}
          />
        )}
      </div>
    </div>
  )
}
