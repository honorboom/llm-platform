import React from 'react'
import { Card, Progress, Row, Col, Statistic, Tooltip } from 'antd'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  MinusCircleOutlined,
  ClockCircleOutlined,
  FileProtectOutlined,
} from '@ant-design/icons'
import { StepResult, RunSummary, Run, RunResult } from '../types/index.ts'
import './StepProgressOverview.css'

interface StepProgressOverviewProps {
  steps: StepResult[]
  summary: RunSummary
  run: Run
}

const formatDuration = (ms: number): string => {
  if (ms < 1000) return `${ms}ms`
  if (ms < 60000) return `${(ms / 1000).toFixed(1)}s`
  const min = Math.floor(ms / 60000)
  const sec = Math.floor((ms % 60000) / 1000)
  return `${min}m ${sec}s`
}

export const StepProgressOverview: React.FC<StepProgressOverviewProps> = ({
  steps,
  summary,
  run,
}) => {
  const passCount = summary.pass_count || 0
  const failCount = summary.fail_count || 0
  const totalSteps = summary.total_steps || steps.length || 1
  const skipCount = totalSteps - passCount - failCount
  const passRate = Math.round((passCount / totalSteps) * 100)

  // 环形图颜色
  let progressColor: string
  if (passRate >= 80) progressColor = '#52c41a'
  else if (passRate >= 50) progressColor = '#faad14'
  else progressColor = '#ff4d4f'

  // 环形图状态
  const progressStatus = run.result === RunResult.PASS ? 'success' as const : 'exception' as const

  return (
    <Card className="step-progress-overview" style={{ marginBottom: 24 }}>
      <Row gutter={24} align="middle">
        {/* 环形进度图 */}
        <Col flex="none">
          <div className="step-progress-circle">
            <Progress
              type="circle"
              percent={passRate}
              size={100}
              strokeColor={progressColor}
              status={progressStatus}
              format={() => (
                <div className="step-progress-circle-inner">
                  <div className="step-progress-circle-value">{passRate}%</div>
                  <div className="step-progress-circle-label">通过率</div>
                </div>
              )}
            />
          </div>
        </Col>

        {/* 步骤状态分段条 + 统计 */}
        <Col flex="auto">
          {/* 分段条 */}
          <div className="step-progress-bar-container">
            <div className="step-progress-bar-label">步骤执行进度</div>
            <div className="step-progress-bar">
              {steps.map((step, index) => {
                let bgColor: string
                if (step.status === 'PASS') bgColor = '#52c41a'
                else if (step.status === 'FAIL') bgColor = '#ff4d4f'
                else bgColor = '#d9d9d9'

                const widthPercent = 100 / totalSteps

                return (
                  <Tooltip
                    key={step.id || index}
                    title={
                      <div>
                        <div>#{step.stepIndex ?? index + 1} {step.stepId}</div>
                        <div>类型: {step.type}</div>
                        <div>状态: {step.status}</div>
                        {step.description && <div>{step.description}</div>}
                        {step.actualDurationMs > 0 && <div>耗时: {step.actualDurationMs}ms</div>}
                      </div>
                    }
                  >
                    <div
                      className="step-progress-bar-segment"
                      style={{
                        width: `${widthPercent}%`,
                        minWidth: 6,
                        backgroundColor: bgColor,
                      }}
                    />
                  </Tooltip>
                )
              })}
            </div>
            <div className="step-progress-bar-legend">
              <span className="step-progress-legend-item">
                <span className="step-progress-legend-dot" style={{ backgroundColor: '#52c41a' }} />
                通过 ({passCount})
              </span>
              <span className="step-progress-legend-item">
                <span className="step-progress-legend-dot" style={{ backgroundColor: '#ff4d4f' }} />
                失败 ({failCount})
              </span>
              {skipCount > 0 && (
                <span className="step-progress-legend-item">
                  <span className="step-progress-legend-dot" style={{ backgroundColor: '#d9d9d9' }} />
                  跳过 ({skipCount})
                </span>
              )}
            </div>
          </div>

          {/* 统计摘要行 */}
          <Row gutter={16} style={{ marginTop: 16 }}>
            <Col xs={8} sm={4}>
              <Statistic
                title="总步骤"
                value={totalSteps}
                valueStyle={{ fontSize: 20 }}
              />
            </Col>
            <Col xs={8} sm={4}>
              <Statistic
                title="通过"
                value={passCount}
                valueStyle={{ fontSize: 20, color: '#52c41a' }}
                prefix={<CheckCircleOutlined />}
              />
            </Col>
            <Col xs={8} sm={4}>
              <Statistic
                title="失败"
                value={failCount}
                valueStyle={{ fontSize: 20, color: '#ff4d4f' }}
                prefix={<CloseCircleOutlined />}
              />
            </Col>
            {skipCount > 0 && (
              <Col xs={8} sm={4}>
                <Statistic
                  title="跳过"
                  value={skipCount}
                  valueStyle={{ fontSize: 20, color: '#8c8c8c' }}
                  prefix={<MinusCircleOutlined />}
                />
              </Col>
            )}
            <Col xs={8} sm={4}>
              <Statistic
                title="断言"
                value={`${summary.assertions_passed}/${summary.total_assertions}`}
                valueStyle={{ fontSize: 20 }}
                prefix={<FileProtectOutlined />}
              />
            </Col>
            <Col xs={8} sm={4}>
              <Statistic
                title="总耗时"
                value={formatDuration(summary.duration_ms || 0)}
                valueStyle={{ fontSize: 20 }}
                prefix={<ClockCircleOutlined />}
              />
            </Col>
          </Row>
        </Col>
      </Row>
    </Card>
  )
}
