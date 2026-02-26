import React, { useState } from 'react'
import { Card, Button, Space, Collapse, Input, message, Modal, Tag } from 'antd'
import {
  SaveOutlined,
  CopyOutlined,
  DownloadOutlined,
  ExclamationCircleOutlined,
  CheckCircleOutlined,
} from '@ant-design/icons'
import { chatApi } from '../api/index.ts'

interface DSLMessageCardProps {
  sessionId: string
  projectId: string
  messageId: string
  dslJson: string | null
  dslError?: string
  userPrompt: string
  onSaveSuccess?: () => void
}

export const DSLMessageCard: React.FC<DSLMessageCardProps> = ({
  sessionId,
  projectId,
  messageId,
  dslJson,
  dslError,
  userPrompt,
  onSaveSuccess,
}) => {
  const [saveVisible, setSaveVisible] = useState(false)
  const [testCaseName, setTestCaseName] = useState('')
  const [saving, setSaving] = useState(false)
  const [editedDsl, setEditedDsl] = useState<string>(dslJson || '')

  // 验证DSL格式
  const validateDsl = (json: string): { valid: boolean; error?: string } => {
    try {
      JSON.parse(json)
      return { valid: true }
    } catch (error) {
      return { valid: false, error: error instanceof Error ? error.message : 'JSON格式错误' }
    }
  }

  // 打开保存弹窗时，自动从 DSL 中提取名称
  const handleOpenSave = () => {
    try {
      const dsl = JSON.parse(editedDsl)
      setTestCaseName(dsl.name || '')
    } catch {
      setTestCaseName('')
    }
    setSaveVisible(true)
  }

  // 处理保存
  const handleSave = async () => {
    if (!testCaseName.trim()) {
      message.error('请输入测试用例名称')
      return
    }

    const validation = validateDsl(editedDsl)
    if (!validation.valid) {
      message.error(`DSL格式错误: ${validation.error}`)
      return
    }

    setSaving(true)
    try {
      await chatApi.saveDslAsTestCase(
        messageId,
        projectId,
        testCaseName,
        editedDsl
      )

      message.success(`测试用例已保存: ${testCaseName}`)
      setSaveVisible(false)
      setTestCaseName('')
      onSaveSuccess?.()
    } catch (error) {
      console.error('保存失败:', error)
      message.error(error instanceof Error ? error.message : '保存失败')
    } finally {
      setSaving(false)
    }
  }

  // 复制DSL到剪贴板
  const handleCopy = () => {
    navigator.clipboard.writeText(editedDsl)
    message.success('已复制到剪贴板')
  }

  // 下载DSL
  const handleDownload = () => {
    const element = document.createElement('a')
    element.setAttribute('href', 'data:application/json;charset=utf-8,' + encodeURIComponent(editedDsl))
    element.setAttribute('download', `testcase_${new Date().getTime()}.json`)
    element.style.display = 'none'
    document.body.appendChild(element)
    element.click()
    document.body.removeChild(element)
    message.success('DSL已下载')
  }

  if (!dslJson && !dslError) {
    return null
  }

  const isValid = !dslError && validateDsl(dslJson || '').valid

  return (
    <Card
      size="small"
      style={{
        marginTop: '12px',
        backgroundColor: isValid ? '#f6ffed' : '#fff1f0',
        borderColor: isValid ? '#b7eb8f' : '#ffccc7',
      }}
      title={
        <Space>
          {isValid ? (
            <>
              <CheckCircleOutlined style={{ color: '#52c41a' }} />
              <span>DSL 已生成</span>
              <Tag color="green">有效</Tag>
            </>
          ) : (
            <>
              <ExclamationCircleOutlined style={{ color: '#ff4d4f' }} />
              <span>DSL 生成有问题</span>
              <Tag color="red">需要修复</Tag>
            </>
          )}
        </Space>
      }
    >
      {/* 错误信息 */}
      {dslError && (
        <div
          style={{
            backgroundColor: '#fff1f0',
            padding: '12px',
            borderRadius: '4px',
            marginBottom: '12px',
            color: '#ff4d4f',
            fontSize: '12px',
          }}
        >
          <strong>错误:</strong>
          <div style={{ marginTop: '8px', whiteSpace: 'pre-wrap', fontFamily: 'monospace' }}>{dslError}</div>
          <div style={{ marginTop: '8px', color: '#999' }}>
            建议: 检查JSON格式是否完整，数组和对象是否闭合
          </div>
        </div>
      )}

      {/* DSL编辑器 */}
      {dslJson && (
        <>
          <div style={{ marginBottom: '8px', fontSize: '12px', color: '#666' }}>DSL JSON (可编辑):</div>
          <Input.TextArea
            value={editedDsl}
            onChange={(e) => setEditedDsl(e.target.value)}
            rows={8}
            style={{ fontFamily: 'monospace', fontSize: '12px' }}
            placeholder="粘贴或编辑DSL JSON..."
          />
        </>
      )}

      {/* 操作按钮 */}
      <Space style={{ marginTop: '12px' }}>
        {dslJson && (
          <>
            <Button
              type="default"
              size="small"
              icon={<CopyOutlined />}
              onClick={handleCopy}
            >
              复制
            </Button>
            <Button
              type="default"
              size="small"
              icon={<DownloadOutlined />}
              onClick={handleDownload}
            >
              下载
            </Button>
          </>
        )}
        <Button
          type="primary"
          size="small"
          icon={<SaveOutlined />}
          onClick={handleOpenSave}
          disabled={!validateDsl(editedDsl).valid}
        >
          保存为用例
        </Button>
      </Space>

      {/* 保存对话框 */}
      <Modal
        title="保存为测试用例"
        open={saveVisible}
        onOk={handleSave}
        onCancel={() => setSaveVisible(false)}
        confirmLoading={saving}
        okText="保存"
        cancelText="取消"
      >
        <div style={{ marginBottom: '16px' }}>
          <label style={{ display: 'block', marginBottom: '8px', fontWeight: 'bold' }}>
            测试用例名称
          </label>
          <Input
            placeholder="例如: 页面导航测试、登录流程测试"
            value={testCaseName}
            onChange={(e) => setTestCaseName(e.target.value)}
            onPressEnter={handleSave}
          />
        </div>

        {/* 验证结果 */}
        <div>
          <label style={{ display: 'block', marginBottom: '8px', fontWeight: 'bold' }}>
            DSL 验证
          </label>
          {validateDsl(editedDsl).valid ? (
            <div style={{ color: '#52c41a' }}>DSL 格式有效，可以保存</div>
          ) : (
            <div style={{ color: '#ff4d4f' }}>DSL 格式错误，请修复后再保存</div>
          )}
        </div>
      </Modal>
    </Card>
  )
}
