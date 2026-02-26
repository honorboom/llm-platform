import React, { useEffect, useRef, useState } from 'react'
import { Avatar, Spin, Button, message } from 'antd'
import { UserOutlined, RobotOutlined, CopyOutlined, CheckOutlined } from '@ant-design/icons'
import ReactMarkdown from 'react-markdown'
import { ChatMessage, ChatSession } from '../types/index.ts'
import { RunCard } from './RunCard.tsx'
import { DSLMessageCard } from './DSLMessageCard.tsx'
import './MessageList.css'

interface MessageListProps {
  messages: ChatMessage[]
  session?: ChatSession
  projectId?: string
  loading?: boolean
  onRefresh?: () => void
}

export const MessageList: React.FC<MessageListProps> = ({ messages, session, projectId, loading = false, onRefresh }) => {
  const messagesEndRef = useRef<HTMLDivElement>(null)
  const [copiedMessageId, setCopiedMessageId] = useState<string | null>(null)
  const [hoveredMessageId, setHoveredMessageId] = useState<string | null>(null)

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' })
  }

  const handleCopyMessage = async (messageId: string, content: string) => {
    try {
      await navigator.clipboard.writeText(content)
      setCopiedMessageId(messageId)
      message.success('已复制到剪贴板')

      // 2秒后恢复复制图标
      setTimeout(() => {
        setCopiedMessageId(null)
      }, 2000)
    } catch (error) {
      console.error('复制失败:', error)
      message.error('复制失败')
    }
  }

  useEffect(() => {
    scrollToBottom()
  }, [messages])

  return (
    <div className="message-list">
      {messages.length === 0 ? (
        <div className="message-list-empty">
          <RobotOutlined style={{ fontSize: 48, color: '#bfbfbf' }} />
          <p>还没有聊天记录</p>
          <p style={{ fontSize: 12, color: '#999' }}>开始输入来创建新对话</p>
        </div>
      ) : (
        messages.map((msg) => (
          <div
            key={msg.id}
            className={`message-item message-${msg.role}`}
            onMouseEnter={() => setHoveredMessageId(msg.id)}
            onMouseLeave={() => setHoveredMessageId(null)}
          >
            <div className="message-container">
              <Avatar
                className="message-avatar"
                icon={msg.role === 'user' ? <UserOutlined /> : <RobotOutlined />}
                src={msg.role === 'assistant' ? '/ai-avatar.png' : undefined}
              />
              <div className="message-content-wrapper">
                <div className="message-bubble">
                  {msg.role === 'assistant' ? (
                    <ReactMarkdown
                      components={{
                        p: ({ node, ...props }) => <p className="md-p" {...props} />,
                        ul: ({ node, ...props }) => <ul className="md-ul" {...props} />,
                        ol: ({ node, ...props }) => <ol className="md-ol" {...props} />,
                        li: ({ node, ...props }) => <li className="md-li" {...props} />,
                        code: ({ node, inline, ...props }) =>
                          inline ? (
                            <code className="md-code-inline" {...props} />
                          ) : (
                            <code className="md-code-block" {...props} />
                          ),
                        blockquote: ({ node, ...props }) => (
                          <blockquote className="md-blockquote" {...props} />
                        ),
                      }}
                    >
                      {msg.content}
                    </ReactMarkdown>
                  ) : (
                    <div style={{ whiteSpace: 'pre-wrap' }}>{msg.content}</div>
                  )}
                </div>

                {/* 操作按钮 - 在hover时显示 */}
                {hoveredMessageId === msg.id && (
                  <div className="message-action-buttons">
                    <Button
                      type="text"
                      size="small"
                      icon={copiedMessageId === msg.id ? <CheckOutlined /> : <CopyOutlined />}
                      onClick={() => handleCopyMessage(msg.id, msg.content)}
                      className={copiedMessageId === msg.id ? 'copy-button-success' : ''}
                      title="复制消息"
                    />
                  </div>
                )}

                {/* DSL 卡片 - 含查看/编辑/保存为用例功能 */}
                {msg.dslJson && session && projectId && (
                  <div className="message-attachments">
                    <DSLMessageCard
                      sessionId={session.id}
                      projectId={projectId}
                      messageId={msg.id}
                      dslJson={msg.dslJson}
                      userPrompt="由AI生成的测试用例"
                      onSaveSuccess={onRefresh}
                    />
                  </div>
                )}
              </div>
            </div>
          </div>
        ))
      )}
      {loading && (
        <div className="message-item message-assistant">
           <div className="message-container">
            <Avatar className="message-avatar" icon={<RobotOutlined />} />
            <div className="message-content-wrapper">
               <div className="message-bubble loading-bubble">
                 <Spin size="small" />
                 <span style={{ marginLeft: 8 }}>正在思考...</span>
               </div>
            </div>
          </div>
        </div>
      )}
      <div ref={messagesEndRef} />
    </div>
  )
}
