import React from 'react'
import {
  Card,
  Collapse,
  Table,
  Tag,
  Space,
  Button,
  Descriptions,
  Divider,
  Statistic,
  Row,
  Col,
  Progress,
} from 'antd'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  DownloadOutlined,
  PrinterOutlined,
  FileProtectOutlined,
  ClockCircleOutlined,
  GlobalOutlined,
} from '@ant-design/icons'
import { Run, RunResult, RunStatus, RunSummary, StepResult, NetworkRequest } from '../types/index.ts'
import { StepProgressOverview } from './StepProgressOverview'
import './ExecutionReportTab.css'

interface ExecutionReportTabProps {
  run: Run
  summary: RunSummary | null
  steps: StepResult[]
  networkRequests: NetworkRequest[]
}

const formatDuration = (ms: number): string => {
  if (ms < 1000) return `${ms}ms`
  if (ms < 60000) return `${(ms / 1000).toFixed(2)}s`
  const min = Math.floor(ms / 60000)
  const sec = Math.floor((ms % 60000) / 1000)
  return `${min}m ${sec}s`
}

const formatTime = (time: string | undefined): string => {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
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

export const ExecutionReportTab: React.FC<ExecutionReportTabProps> = ({
  run,
  summary,
  steps,
  networkRequests,
}) => {
  const passedSteps = steps.filter((s) => s.status === 'PASS')
  const failedSteps = steps.filter((s) => s.status === 'FAIL')
  const skippedSteps = steps.filter((s) => s.status === 'SKIP')
  const stepsWithAssertions = steps.filter((s) => s.totalAssertions > 0)

  // 生成 Markdown 报告
  const generateMarkdownReport = (): string => {
    let md = `# 测试执行报告\n\n`
    md += `## 基本信息\n\n`
    md += `| 项目 | 值 |\n|------|----|\n`
    md += `| 运行 ID | \`${run.id}\` |\n`
    md += `| 状态 | ${run.status} |\n`
    md += `| 结果 | ${run.result || '-'} |\n`
    md += `| 触发方式 | ${run.triggeredBy || '-'} |\n`
    md += `| 开始时间 | ${formatTime(run.startedAt)} |\n`
    md += `| 结束时间 | ${formatTime(run.endedAt)} |\n`
    md += `| 总耗时 | ${formatDuration(run.durationMs || 0)} |\n\n`

    if (summary) {
      const passRate = summary.total_steps > 0
        ? Math.round((summary.pass_count / summary.total_steps) * 100)
        : 0
      md += `## 执行摘要\n\n`
      md += `- **通过率**: ${passRate}%\n`
      md += `- **总步骤**: ${summary.total_steps}\n`
      md += `- **通过**: ${summary.pass_count}\n`
      md += `- **失败**: ${summary.fail_count}\n`
      md += `- **断言**: ${summary.assertions_passed}/${summary.total_assertions}\n\n`
    }

    md += `## 步骤详情\n\n`
    md += `| # | Step ID | 类型 | 状态 | 耗时 | 断言 | 描述 |\n`
    md += `|---|---------|------|------|------|------|------|\n`
    steps.forEach((step, index) => {
      const duration = step.actualDurationMs || step.timingMs || 0
      const statusEmoji = step.status === 'PASS' ? 'PASS' : step.status === 'FAIL' ? 'FAIL' : 'SKIP'
      md += `| ${step.stepIndex ?? index + 1} | ${step.stepId} | ${getStepTypeLabel(step.type)} | ${statusEmoji} | ${formatDuration(duration)} | ${step.assertionsPassed}/${step.totalAssertions} | ${step.description || '-'} |\n`
    })

    if (failedSteps.length > 0) {
      md += `\n## 失败详情\n\n`
      failedSteps.forEach((step) => {
        md += `### Step #${step.stepIndex}: ${step.stepId} (${getStepTypeLabel(step.type)})\n\n`
        md += `- **错误信息**: ${step.error || '未知错误'}\n`
        if (step.errorType) md += `- **错误类型**: ${step.errorType}\n`
        if (step.input) md += `- **输入**: \`${JSON.stringify(step.input)}\`\n`
        if (step.output) md += `- **输出**: \`${JSON.stringify(step.output)}\`\n`
        md += `\n`
      })
    }

    if (networkRequests.length > 0) {
      md += `## 网络请求摘要\n\n`
      md += `- **总请求数**: ${networkRequests.length}\n`
      const successCount = networkRequests.filter((r) => r.statusCode >= 200 && r.statusCode < 400).length
      md += `- **成功请求**: ${successCount}\n`
      md += `- **失败请求**: ${networkRequests.length - successCount}\n`
      const avgTime = networkRequests.reduce((sum, r) => sum + r.responseTimeMs, 0) / networkRequests.length
      md += `- **平均响应时间**: ${avgTime.toFixed(0)}ms\n\n`
    }

    md += `\n---\n*报告生成时间: ${new Date().toLocaleString('zh-CN')}*\n`
    return md
  }

  // 导出 Markdown
  const handleExportMarkdown = () => {
    const md = generateMarkdownReport()
    const blob = new Blob(['\ufeff' + md], { type: 'text/markdown;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `test-report-${run.id.substring(0, 8)}.md`
    a.click()
    URL.revokeObjectURL(url)
  }

  // 打印报告
  const handlePrint = () => {
    window.print()
  }

  // 断言明细表列定义
  const assertionColumns = [
    {
      title: '#',
      dataIndex: 'stepIndex',
      key: 'stepIndex',
      width: 50,
    },
    {
      title: 'Step ID',
      dataIndex: 'stepId',
      key: 'stepId',
      width: 100,
    },
    {
      title: '类型',
      dataIndex: 'type',
      key: 'type',
      width: 120,
      render: (type: string) => (
        <Tag>{getStepTypeLabel(type)}</Tag>
      ),
    },
    {
      title: '断言通过',
      dataIndex: 'assertionsPassed',
      key: 'assertionsPassed',
      width: 80,
      render: (val: number) => <span style={{ color: '#52c41a' }}>{val}</span>,
    },
    {
      title: '断言总数',
      dataIndex: 'totalAssertions',
      key: 'totalAssertions',
      width: 80,
    },
    {
      title: '通过率',
      key: 'rate',
      width: 100,
      render: (_: any, record: StepResult) => {
        const rate = record.totalAssertions > 0
          ? Math.round((record.assertionsPassed / record.totalAssertions) * 100)
          : 0
        return (
          <Progress
            percent={rate}
            size="small"
            status={rate === 100 ? 'success' : 'exception'}
            style={{ width: 80 }}
          />
        )
      },
    },
    {
      title: '状态',
      dataIndex: 'status',
      key: 'status',
      width: 80,
      render: (status: string) => (
        <Tag color={status === 'PASS' ? 'green' : status === 'FAIL' ? 'red' : 'default'}>
          {status === 'PASS' ? '通过' : status === 'FAIL' ? '失败' : '跳过'}
        </Tag>
      ),
    },
  ]

  // 流程校验 -- 通过步骤列表
  const passedStepItems = passedSteps.map((step, index) => {
    const duration = step.actualDurationMs || step.timingMs || 0
    return (
      <div key={step.id || index} className="report-step-row report-step-row--pass">
        <Space size="small">
          <CheckCircleOutlined style={{ color: '#52c41a' }} />
          <span className="report-step-index">#{step.stepIndex ?? index + 1}</span>
          <Tag>{getStepTypeLabel(step.type)}</Tag>
          <span className="report-step-desc">{step.description || step.stepId}</span>
          <span className="report-step-duration">{formatDuration(duration)}</span>
          {step.totalAssertions > 0 && (
            <span className="report-step-assertions">
              断言: {step.assertionsPassed}/{step.totalAssertions}
            </span>
          )}
          <Tag color="green">通过</Tag>
        </Space>
      </div>
    )
  })

  // 流程校验 -- 失败步骤卡片
  const failedStepCards = failedSteps.map((step, index) => {
    const duration = step.actualDurationMs || step.timingMs || 0
    return (
      <Card
        key={step.id || index}
        size="small"
        className="report-failed-step-card"
      >
        <div className="report-step-row">
          <Space size="small">
            <CloseCircleOutlined style={{ color: '#ff4d4f' }} />
            <span className="report-step-index">#{step.stepIndex ?? index + 1}</span>
            <Tag>{getStepTypeLabel(step.type)}</Tag>
            <span className="report-step-desc">{step.description || step.stepId}</span>
            <span className="report-step-duration">{formatDuration(duration)}</span>
            <Tag color="red">失败</Tag>
          </Space>
        </div>
        {step.error && (
          <div className="report-error-box">
            <div className="report-error-label">错误信息:</div>
            <div className="report-error-message">{step.error}</div>
          </div>
        )}
        {step.errorType && (
          <div style={{ marginTop: 4, fontSize: 12 }}>
            错误类型: <Tag color="red" style={{ fontSize: 11 }}>{step.errorType}</Tag>
          </div>
        )}
        {step.input && (
          <div className="report-io-section">
            <span className="report-io-label">输入:</span>
            <pre className="report-io-content">{JSON.stringify(step.input, null, 2)}</pre>
          </div>
        )}
        {step.output && (
          <div className="report-io-section">
            <span className="report-io-label">输出:</span>
            <pre className="report-io-content">{JSON.stringify(step.output, null, 2)}</pre>
          </div>
        )}
      </Card>
    )
  })

  // 网络请求统计
  const networkSuccessCount = networkRequests.filter(
    (r) => r.statusCode >= 200 && r.statusCode < 400
  ).length
  const networkFailCount = networkRequests.length - networkSuccessCount
  const avgResponseTime =
    networkRequests.length > 0
      ? networkRequests.reduce((sum, r) => sum + r.responseTimeMs, 0) / networkRequests.length
      : 0

  return (
    <div className="execution-report-tab">
      {/* 报告头部 */}
      <Card className="report-header-card" style={{ marginBottom: 24 }}>
        <Descriptions
          title={
            <Space>
              <FileProtectOutlined />
              <span>测试执行报告</span>
              <Tag
                color={run.result === RunResult.PASS ? 'green' : run.result === RunResult.FAIL ? 'red' : 'default'}
                style={{ fontSize: 14, padding: '2px 12px' }}
              >
                {run.result === RunResult.PASS ? '通过' : run.result === RunResult.FAIL ? '失败' : run.result || run.status}
              </Tag>
            </Space>
          }
          column={{ xs: 1, sm: 2, md: 3 }}
          size="small"
        >
          <Descriptions.Item label="运行 ID">
            <code>{run.id}</code>
          </Descriptions.Item>
          <Descriptions.Item label="触发方式">
            {run.triggeredBy || '-'}
          </Descriptions.Item>
          <Descriptions.Item label="总耗时">
            {formatDuration(run.durationMs || 0)}
          </Descriptions.Item>
          <Descriptions.Item label="开始时间">
            {formatTime(run.startedAt)}
          </Descriptions.Item>
          <Descriptions.Item label="结束时间">
            {formatTime(run.endedAt)}
          </Descriptions.Item>
          <Descriptions.Item label="状态">
            <Tag color={run.status === RunStatus.DONE ? 'green' : run.status === RunStatus.ERROR ? 'red' : 'blue'}>
              {run.status}
            </Tag>
          </Descriptions.Item>
        </Descriptions>
      </Card>

      {/* 步骤进度总览 */}
      {summary && <StepProgressOverview steps={steps} summary={summary} run={run} />}

      {/* 流程校验结果 */}
      <Card title="流程校验详情" style={{ marginBottom: 24 }}>
        {steps.length === 0 ? (
          <div style={{ textAlign: 'center', padding: 40, color: '#999' }}>暂无步骤数据</div>
        ) : (
          <Collapse
            defaultActiveKey={failedSteps.length > 0 ? ['failed'] : ['passed']}
            items={[
              ...(failedSteps.length > 0
                ? [
                    {
                      key: 'failed',
                      label: (
                        <Space>
                          <CloseCircleOutlined style={{ color: '#ff4d4f' }} />
                          <span>失败步骤 ({failedSteps.length})</span>
                        </Space>
                      ),
                      children: <div>{failedStepCards}</div>,
                    },
                  ]
                : []),
              ...(passedSteps.length > 0
                ? [
                    {
                      key: 'passed',
                      label: (
                        <Space>
                          <CheckCircleOutlined style={{ color: '#52c41a' }} />
                          <span>通过步骤 ({passedSteps.length})</span>
                        </Space>
                      ),
                      children: <div>{passedStepItems}</div>,
                    },
                  ]
                : []),
              ...(skippedSteps.length > 0
                ? [
                    {
                      key: 'skipped',
                      label: (
                        <Space>
                          <span style={{ color: '#8c8c8c' }}>跳过步骤 ({skippedSteps.length})</span>
                        </Space>
                      ),
                      children: (
                        <div>
                          {skippedSteps.map((step, index) => (
                            <div key={step.id || index} className="report-step-row report-step-row--skip">
                              <Space size="small">
                                <span className="report-step-index">#{step.stepIndex ?? index + 1}</span>
                                <Tag>{getStepTypeLabel(step.type)}</Tag>
                                <span className="report-step-desc">{step.description || step.stepId}</span>
                                <Tag>跳过</Tag>
                              </Space>
                            </div>
                          ))}
                        </div>
                      ),
                    },
                  ]
                : []),
            ]}
          />
        )}
      </Card>

      {/* 断言明细表 */}
      {stepsWithAssertions.length > 0 && (
        <Card title="断言明细" style={{ marginBottom: 24 }}>
          <Table
            columns={assertionColumns}
            dataSource={stepsWithAssertions}
            rowKey="id"
            pagination={false}
            size="small"
          />
        </Card>
      )}

      {/* 网络请求摘要 */}
      {networkRequests.length > 0 && (
        <Card title="网络请求摘要" style={{ marginBottom: 24 }}>
          <Row gutter={16}>
            <Col xs={12} sm={6}>
              <Statistic
                title="总请求数"
                value={networkRequests.length}
                prefix={<GlobalOutlined />}
              />
            </Col>
            <Col xs={12} sm={6}>
              <Statistic
                title="成功"
                value={networkSuccessCount}
                valueStyle={{ color: '#52c41a' }}
              />
            </Col>
            <Col xs={12} sm={6}>
              <Statistic
                title="失败"
                value={networkFailCount}
                valueStyle={{ color: networkFailCount > 0 ? '#ff4d4f' : undefined }}
              />
            </Col>
            <Col xs={12} sm={6}>
              <Statistic
                title="平均响应时间"
                value={`${avgResponseTime.toFixed(0)}ms`}
                prefix={<ClockCircleOutlined />}
              />
            </Col>
          </Row>
        </Card>
      )}

      {/* 预算使用情况 */}
      {summary && summary.budgets_used && (
        <Card title="预算使用情况" style={{ marginBottom: 24 }}>
          <Row gutter={16}>
            <Col xs={24} sm={8}>
              <div style={{ marginBottom: 12 }}>
                <div style={{ marginBottom: 4, fontSize: 13 }}>
                  步骤: {summary.budgets_used.steps_used} / {summary.budgets_used.max_steps}
                </div>
                <Progress
                  percent={Math.min(100, (summary.budgets_used.steps_used / summary.budgets_used.max_steps) * 100)}
                  size="small"
                />
              </div>
            </Col>
            <Col xs={24} sm={8}>
              <div style={{ marginBottom: 12 }}>
                <div style={{ marginBottom: 4, fontSize: 13 }}>
                  时间: {summary.budgets_used.time_used_sec}s / {summary.budgets_used.max_time_sec}s
                </div>
                <Progress
                  percent={Math.min(100, (summary.budgets_used.time_used_sec / summary.budgets_used.max_time_sec) * 100)}
                  size="small"
                />
              </div>
            </Col>
            <Col xs={24} sm={8}>
              <div style={{ marginBottom: 12 }}>
                <div style={{ marginBottom: 4, fontSize: 13 }}>
                  API: {summary.budgets_used.api_calls_used} / {summary.budgets_used.max_api_calls}
                </div>
                <Progress
                  percent={Math.min(100, (summary.budgets_used.api_calls_used / summary.budgets_used.max_api_calls) * 100)}
                  size="small"
                />
              </div>
            </Col>
          </Row>
        </Card>
      )}

      <Divider />

      {/* 导出按钮 */}
      <div className="report-export-actions">
        <Space>
          <Button icon={<DownloadOutlined />} onClick={handleExportMarkdown}>
            导出 Markdown
          </Button>
          <Button icon={<PrinterOutlined />} onClick={handlePrint}>
            打印报告
          </Button>
        </Space>
      </div>
    </div>
  )
}
