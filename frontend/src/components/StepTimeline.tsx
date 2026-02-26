import React from 'react'
import { Timeline, Tag, Space, Tooltip, Card } from 'antd'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  MinusCircleOutlined,
  LoadingOutlined,
  GlobalOutlined,
  EditOutlined,
  ApiOutlined,
  ClockCircleOutlined,
  AimOutlined,
  CheckSquareOutlined,
} from '@ant-design/icons'
import { StepResult } from '../types/index.ts'
import './StepTimeline.css'

interface StepTimelineProps {
  steps: StepResult[]
  currentStepIndex?: number
  isRunning?: boolean
}

// 步骤类型 → 颜色映射
const stepTypeColorMap: Record<string, string> = {
  'ui.goto': 'blue',
  'ui.click': 'cyan',
  'ui.fill': 'geekblue',
  'ui.select': 'geekblue',
  'ui.expect_visible': 'orange',
  'ui.expect_text': 'orange',
  'ui.expect_enabled': 'orange',
  'ui.wait_for': 'default',
  'ui.screenshot': 'purple',
  'ui.hover': 'cyan',
  'ui.press': 'cyan',
  'ui.drag': 'cyan',
  'net.expect_request': 'volcano',
  'net.expect_response': 'volcano',
  'api.request': 'purple',
  ui_navigate: 'blue',
  ui_click: 'cyan',
  ui_input: 'geekblue',
  api_request: 'purple',
  assertion: 'orange',
  wait: 'default',
}

// 步骤类型 → 图标映射
const stepTypeIconMap: Record<string, React.ReactNode> = {
  'ui.goto': <GlobalOutlined />,
  'ui.click': <AimOutlined />,
  'ui.fill': <EditOutlined />,
  'ui.select': <EditOutlined />,
  'ui.expect_visible': <CheckSquareOutlined />,
  'ui.expect_text': <CheckSquareOutlined />,
  'ui.expect_enabled': <CheckSquareOutlined />,
  'ui.wait_for': <ClockCircleOutlined />,
  'ui.hover': <AimOutlined />,
  'ui.press': <AimOutlined />,
  'net.expect_request': <GlobalOutlined />,
  'api.request': <ApiOutlined />,
  ui_navigate: <GlobalOutlined />,
  ui_click: <AimOutlined />,
  ui_input: <EditOutlined />,
  api_request: <ApiOutlined />,
  assertion: <CheckSquareOutlined />,
  wait: <ClockCircleOutlined />,
}

const getStepTypeLabel = (type: string): string => {
  const labelMap: Record<string, string> = {
    'ui.goto': '页面导航',
    'ui.click': '点击',
    'ui.fill': '输入',
    'ui.select': '选择',
    'ui.expect_visible': '可见断言',
    'ui.expect_text': '文本断言',
    'ui.expect_enabled': '启用断言',
    'ui.wait_for': '等待',
    'ui.screenshot': '截图',
    'ui.hover': '悬停',
    'ui.press': '按键',
    'ui.drag': '拖拽',
    'net.expect_request': '网络请求断言',
    'net.expect_response': '网络响应断言',
    'api.request': 'API 请求',
    ui_navigate: '页面导航',
    ui_click: '点击',
    ui_input: '输入',
    api_request: 'API 请求',
    assertion: '断言',
    wait: '等待',
  }
  return labelMap[type] || type
}

const formatDuration = (ms: number): string => {
  if (ms < 1000) return `${ms}ms`
  return `${(ms / 1000).toFixed(2)}s`
}

export const StepTimeline: React.FC<StepTimelineProps> = ({
  steps,
  currentStepIndex,
  isRunning = false,
}) => {
  const items = steps.map((step, index) => {
    const isCurrentStep = isRunning && index === (currentStepIndex ?? steps.length - 1)
    const isFailed = step.status === 'FAIL'
    const isPassed = step.status === 'PASS'

    // 确定节点颜色和图标
    let dotColor: string
    let dotIcon: React.ReactNode

    if (isCurrentStep) {
      dotColor = 'blue'
      dotIcon = <LoadingOutlined style={{ fontSize: 16 }} />
    } else if (isPassed) {
      dotColor = 'green'
      dotIcon = <CheckCircleOutlined style={{ fontSize: 16 }} />
    } else if (isFailed) {
      dotColor = 'red'
      dotIcon = <CloseCircleOutlined style={{ fontSize: 16 }} />
    } else {
      dotColor = 'gray'
      dotIcon = <MinusCircleOutlined style={{ fontSize: 16 }} />
    }

    const duration = step.actualDurationMs || step.timingMs || 0

    return {
      key: step.id || `step-${index}`,
      color: dotColor,
      dot: dotIcon,
      children: (
        <div className={`step-timeline-item ${isFailed ? 'step-timeline-item--failed' : ''}`}>
          {/* 步骤头部信息 */}
          <div className="step-timeline-header">
            <Space size="small" wrap>
              <span className="step-timeline-index">#{step.stepIndex ?? index + 1}</span>
              <Tag
                icon={stepTypeIconMap[step.type]}
                color={stepTypeColorMap[step.type] || 'default'}
              >
                {getStepTypeLabel(step.type)}
              </Tag>
              <Tag color={isPassed ? 'green' : isFailed ? 'red' : 'default'}>
                {isPassed ? '通过' : isFailed ? '失败' : '跳过'}
              </Tag>
              {duration > 0 && (
                <Tooltip title={`${duration}ms`}>
                  <span className="step-timeline-duration">
                    <ClockCircleOutlined /> {formatDuration(duration)}
                  </span>
                </Tooltip>
              )}
              {step.totalAssertions > 0 && (
                <span
                  className={`step-timeline-assertions ${
                    step.assertionsPassed < step.totalAssertions
                      ? 'step-timeline-assertions--partial'
                      : ''
                  }`}
                >
                  断言: {step.assertionsPassed}/{step.totalAssertions}
                </span>
              )}
            </Space>
          </div>

          {/* 步骤描述 */}
          {step.description && (
            <div className="step-timeline-description">{step.description}</div>
          )}

          {/* 步骤 ID */}
          <div className="step-timeline-step-id">
            Step ID: {step.stepId}
          </div>

          {/* 失败步骤的错误详情 */}
          {isFailed && step.error && (
            <Card
              size="small"
              className="step-timeline-error-card"
            >
              <div className="step-timeline-error-title">错误信息</div>
              <div className="step-timeline-error-message">{step.error}</div>
              {step.errorType && (
                <div className="step-timeline-error-type">
                  错误类型: <Tag color="red">{step.errorType}</Tag>
                </div>
              )}
            </Card>
          )}

          {/* 失败步骤的输入输出 */}
          {isFailed && (step.input || step.output) && (
            <div className="step-timeline-io">
              {step.input && (
                <div className="step-timeline-io-section">
                  <span className="step-timeline-io-label">输入:</span>
                  <pre className="step-timeline-io-content">
                    {JSON.stringify(step.input, null, 2)}
                  </pre>
                </div>
              )}
              {step.output && (
                <div className="step-timeline-io-section">
                  <span className="step-timeline-io-label">输出:</span>
                  <pre className="step-timeline-io-content">
                    {JSON.stringify(step.output, null, 2)}
                  </pre>
                </div>
              )}
            </div>
          )}
        </div>
      ),
    }
  })

  if (steps.length === 0) {
    return <div style={{ textAlign: 'center', padding: '40px', color: '#999' }}>暂无步骤数据</div>
  }

  return (
    <div className="step-timeline-container">
      <Timeline items={items} />
    </div>
  )
}
