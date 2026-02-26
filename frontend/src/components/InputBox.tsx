import React, { useState, forwardRef } from 'react'
import { Input, Button, Space, Tooltip } from 'antd'
import { SendOutlined, LoadingOutlined } from '@ant-design/icons'
import './InputBox.css'

interface InputBoxProps {
  onSendMessage: (message: string) => void
  loading?: boolean
  placeholder?: string
}

export const InputBox = forwardRef<any, InputBoxProps>(({
  onSendMessage,
  loading = false,
  placeholder = '输入消息... (Shift+Enter 换行, Enter 发送)',
}, ref) => {
  const [message, setMessage] = useState('')

  const handleSend = () => {
    if (message.trim()) {
      onSendMessage(message)
      setMessage('')
    }
  }

  const handleKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      handleSend()
    }
  }

  // 暴露设置消息的方法
  React.useImperativeHandle(ref, () => ({
    setMessage,
  }))

  return (
    <div className="input-box">
      <div className="input-box-container">
        <Input.TextArea
          className="input-box-input"
          value={message}
          onChange={(e) => setMessage(e.target.value)}
          onKeyDown={handleKeyDown}
          placeholder={placeholder}
          disabled={loading}
          autoSize={{ minRows: 2, maxRows: 6 }}
          bordered={false}
        />
        <div className="input-actions">
          <Space>
            <span className="char-count">{message.length} 字</span>
            <Tooltip title="按 Enter 发送，Shift+Enter 换行">
              <Button
                type="primary"
                shape="circle"
                icon={loading ? <LoadingOutlined /> : <SendOutlined />}
                onClick={handleSend}
                disabled={!message.trim() || loading}
                loading={loading}
                size="middle"
              />
            </Tooltip>
          </Space>
        </div>
      </div>
      <div style={{ textAlign: 'center', fontSize: '12px', color: '#94a3b8', marginTop: -4 }}>
        AI 内容可能不准确，请核实重要信息。
      </div>
    </div>
  )
})
