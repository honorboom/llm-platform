import React, { useEffect, useState } from 'react'
import {
  Card,
  Form,
  Input,
  Select,
  Button,
  Space,
  message,
  Divider,
  Row,
  Col,
  Switch,
  InputNumber,
  Spin,
  Alert,
} from 'antd'
import {
  SaveOutlined,
  ReloadOutlined,
  EyeOutlined,
  EyeInvisibleOutlined,
} from '@ant-design/icons'

interface Settings {
  apiKey: string
  model: string
  temperature: number
  maxTokens: number
  topP: number
  enableHistory: boolean
  autoSave: boolean
}

const DEFAULT_SETTINGS: Settings = {
  apiKey: '',
  model: 'claude-opus-4-6',
  temperature: 0.7,
  maxTokens: 4096,
  topP: 1,
  enableHistory: true,
  autoSave: true,
}

const MODEL_OPTIONS = [
  { label: 'Claude Opus 4.6 (推荐)', value: 'claude-opus-4-6' },
  { label: 'Claude Sonnet 4', value: 'claude-sonnet-4' },
  { label: 'Claude Haiku 4.5', value: 'claude-haiku-4-5' },
]

export const Settings: React.FC = () => {
  const [form] = Form.useForm()
  const [loading, setLoading] = useState(false)
  const [settings, setSettings] = useState<Settings>(DEFAULT_SETTINGS)
  const [showApiKey, setShowApiKey] = useState(false)
  const [isSaved, setIsSaved] = useState(true)

  // 从本地存储加载设置
  const loadSettings = () => {
    try {
      const saved = localStorage.getItem('llm-settings')
      if (saved) {
        const parsed = JSON.parse(saved)
        const mergedSettings = { ...DEFAULT_SETTINGS, ...parsed }
        setSettings(mergedSettings)
        form.setFieldsValue(mergedSettings)
      } else {
        form.setFieldsValue(DEFAULT_SETTINGS)
      }
    } catch (error) {
      message.error('加载设置失败')
      console.error('Failed to load settings:', error)
    }
  }

  // 保存设置到本地存储
  const saveSettings = async () => {
    try {
      setLoading(true)
      const values = await form.validateFields()

      // 保存到本地存储
      localStorage.setItem('llm-settings', JSON.stringify(values))
      setSettings(values)
      setIsSaved(true)

      message.success('设置已保存')
    } catch (error) {
      console.error('Save failed:', error)
      message.error('保存设置失败')
    } finally {
      setLoading(false)
    }
  }

  // 重置为默认设置
  const resetSettings = () => {
    form.setFieldsValue(DEFAULT_SETTINGS)
    setIsSaved(false)
  }

  // 加载保存的设置
  const handleFieldChange = () => {
    setIsSaved(false)
  }

  useEffect(() => {
    loadSettings()
  }, [])

  return (
    <Spin spinning={loading}>
      <div>
        <div style={{ marginBottom: '24px' }}>
          <h1>系统设置</h1>
          <p style={{ color: '#666' }}>配置 API Key、模型参数和其他选项</p>
        </div>

        {!isSaved && (
          <Alert
            message="您有未保存的更改"
            type="warning"
            showIcon
            style={{ marginBottom: '24px' }}
          />
        )}

        <Form
          form={form}
          layout="vertical"
          onValuesChange={handleFieldChange}
          autoComplete="off"
        >
          {/* API Key 配置 */}
          <Card
            title="API Key 配置"
            style={{ marginBottom: '24px' }}
            type="inner"
          >
            <Form.Item
              label="Anthropic API Key"
              name="apiKey"
              rules={[
                { required: true, message: '请输入 API Key' },
                { min: 10, message: 'API Key 格式不正确' },
              ]}
            >
              <Input.Password
                placeholder="sk-ant-... (从 console.anthropic.com 获取)"
                visibilityToggle={{
                  visible: showApiKey,
                  onVisibleChange: setShowApiKey,
                }}
                prefix={
                  showApiKey ? <EyeOutlined /> : <EyeInvisibleOutlined />
                }
              />
            </Form.Item>

            <Alert
              message="API Key 仅保存在浏览器本地，不会上传到服务器"
              type="info"
              showIcon
              style={{ marginTop: '12px' }}
            />
          </Card>

          {/* 模型配置 */}
          <Card
            title="模型配置"
            style={{ marginBottom: '24px' }}
            type="inner"
          >
            <Form.Item
              label="选择模型"
              name="model"
              rules={[{ required: true, message: '请选择模型' }]}
            >
              <Select
                options={MODEL_OPTIONS}
                placeholder="选择 LLM 模型"
              />
            </Form.Item>

            <Divider dashed />

            <Row gutter={[16, 16]}>
              <Col xs={24} sm={12}>
                <Form.Item
                  label="Temperature (创意度)"
                  name="temperature"
                  rules={[{ required: true, message: '请输入 Temperature' }]}
                  tooltip="值越高回复越有创意，越低越严谨 (0-2)"
                >
                  <InputNumber
                    min={0}
                    max={2}
                    step={0.1}
                    style={{ width: '100%' }}
                  />
                </Form.Item>
              </Col>

              <Col xs={24} sm={12}>
                <Form.Item
                  label="最大 Token 数"
                  name="maxTokens"
                  rules={[{ required: true, message: '请输入最大 Token 数' }]}
                  tooltip="单次回复的最大 Token 数"
                >
                  <InputNumber
                    min={1}
                    max={4096}
                    step={100}
                    style={{ width: '100%' }}
                  />
                </Form.Item>
              </Col>

              <Col xs={24} sm={12}>
                <Form.Item
                  label="Top P (多样性)"
                  name="topP"
                  rules={[{ required: true, message: '请输入 Top P' }]}
                  tooltip="0-1 之间，控制 token 选择的多样性"
                >
                  <InputNumber
                    min={0}
                    max={1}
                    step={0.1}
                    style={{ width: '100%' }}
                  />
                </Form.Item>
              </Col>
            </Row>
          </Card>

          {/* 功能设置 */}
          <Card
            title="功能设置"
            style={{ marginBottom: '24px' }}
            type="inner"
          >
            <Form.Item
              label="启用对话历史"
              name="enableHistory"
              valuePropName="checked"
            >
              <Switch />
            </Form.Item>

            <Form.Item
              label="启用自动保存"
              name="autoSave"
              valuePropName="checked"
              tooltip="启用后，您的对话将自动保存到数据库"
            >
              <Switch />
            </Form.Item>
          </Card>

          {/* 操作按钮 */}
          <Card type="inner">
            <Space>
              <Button
                type="primary"
                size="large"
                icon={<SaveOutlined />}
                onClick={saveSettings}
                loading={loading}
              >
                保存设置
              </Button>

              <Button
                size="large"
                icon={<ReloadOutlined />}
                onClick={resetSettings}
              >
                重置为默认
              </Button>
            </Space>
          </Card>

          {/* 帮助信息 */}
          <Card
            title="帮助"
            style={{ marginTop: '24px' }}
            type="inner"
          >
            <div style={{ lineHeight: '1.8' }}>
              <h4>如何获取 API Key？</h4>
              <ol>
                <li>访问 <a href="https://console.anthropic.com" target="_blank" rel="noopener noreferrer">console.anthropic.com</a></li>
                <li>登录或注册您的账户</li>
                <li>在左侧菜单选择 "API Keys"</li>
                <li>点击 "Create Key" 生成新的 API Key</li>
                <li>复制 API Key 并粘贴到上面的输入框</li>
              </ol>

              <h4 style={{ marginTop: '16px' }}>模型说明</h4>
              <ul>
                <li><strong>Claude Opus 4.6：</strong>最强大的模型，适合复杂任务（推荐用于测试）</li>
                <li><strong>Claude Sonnet 4：</strong>平衡性能，适合大多数应用</li>
                <li><strong>Claude Haiku 4.5：</strong>最快最轻量，适合低延迟场景</li>
              </ul>

              <h4 style={{ marginTop: '16px' }}>隐私说明</h4>
              <p>
                您的 API Key 仅保存在浏览器的本地存储（localStorage）中，不会被发送到任何外部服务器或数据库。
                这意味着：
              </p>
              <ul>
                <li>✅ 您的凭证完全安全</li>
                <li>✅ 不同的浏览器/设备需要单独配置</li>
                <li>✅ 清除浏览器数据会删除 API Key</li>
              </ul>
            </div>
          </Card>
        </Form>
      </div>
    </Spin>
  )
}
