import React, { useState, useEffect } from 'react'
import { Card, Tag, Space, Statistic, Row, Col, Collapse, Button, Spin, Empty } from 'antd'
import {
  CheckCircleOutlined,
  CloseCircleOutlined,
  ClockCircleOutlined,
  FileTextOutlined,
  PictureOutlined,
  GlobalOutlined,
  CodeOutlined,
} from '@ant-design/icons'
import { Run, RunStatus, RunResult, StepResult, Artifact, ArtifactType } from '../types/index.ts'
import { runApi, stepResultApi, artifactApi } from '../api/index.ts'
import './RunCard.css'

interface RunCardProps {
  runId: string
  onRunStatusChange?: (status: RunStatus, result?: RunResult) => void
}

export const RunCard: React.FC<RunCardProps> = ({ runId, onRunStatusChange }) => {
  const [run, setRun] = useState<Run | null>(null)
  const [steps, setSteps] = useState<StepResult[]>([])
  const [artifacts, setArtifacts] = useState<Artifact[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  // 轮询 run 状态直到 done 或 error
  useEffect(() => {
    const fetchRunData = async () => {
      try {
        const runRes = await runApi.getById(runId)
        const newRun = runRes.data

        setRun(newRun)

        if (newRun.status !== RunStatus.RUNNING && newRun.status !== RunStatus.QUEUED) {
          // 运行完成，获取步骤结果和工件
          const [stepsRes, artifactsRes] = await Promise.all([
            stepResultApi.getByRunId(runId),
            artifactApi.getByRunId(runId),
          ])
          setSteps(stepsRes.data)
          setArtifacts(artifactsRes.data)
          setLoading(false)

          // 通知父组件状态变化
          if (onRunStatusChange) {
            onRunStatusChange(newRun.status, newRun.result)
          }
        } else {
          // 继续轮询
          setLoading(false)
          setTimeout(fetchRunData, 2000)
        }
      } catch (err) {
        setError(err instanceof Error ? err.message : '加载失败')
        setLoading(false)
      }
    }

    fetchRunData()
  }, [runId, onRunStatusChange])

  if (loading && !run) {
    return <Spin />
  }

  if (error) {
    return <Empty description={error} />
  }

  if (!run) {
    return <Empty description="未找到运行数据" />
  }

  const statusConfig = {
    [RunStatus.QUEUED]: { color: 'default', icon: <ClockCircleOutlined /> },
    [RunStatus.RUNNING]: { color: 'processing', icon: <Spin /> },
    [RunStatus.DONE]: {
      color: run.result === RunResult.PASS ? 'success' : 'error',
      icon: run.result === RunResult.PASS ? <CheckCircleOutlined /> : <CloseCircleOutlined />,
    },
    [RunStatus.ERROR]: { color: 'error', icon: <CloseCircleOutlined /> },
  }

  const statusInfo = statusConfig[run.status]

  const failedSteps = steps.filter((s) => s.status === 'FAIL')
  const durationMs = run.startedAt && run.endedAt
    ? new Date(run.endedAt).getTime() - new Date(run.startedAt).getTime()
    : 0

  const artifactsByType = {
    [ArtifactType.TRACE]: artifacts.filter((a) => a.type === ArtifactType.TRACE),
    [ArtifactType.SCREENSHOT]: artifacts.filter((a) => a.type === ArtifactType.SCREENSHOT),
    [ArtifactType.NETWORK]: artifacts.filter((a) => a.type === ArtifactType.NETWORK),
    [ArtifactType.API_DUMP]: artifacts.filter((a) => a.type === ArtifactType.API_DUMP),
  }

  const artifactItems = [
    { type: ArtifactType.TRACE, icon: <FileTextOutlined />, label: '执行链' },
    { type: ArtifactType.SCREENSHOT, icon: <PictureOutlined />, label: '截图' },
    { type: ArtifactType.NETWORK, icon: <GlobalOutlined />, label: '网络' },
    { type: ArtifactType.API_DUMP, icon: <CodeOutlined />, label: 'API' },
  ].filter((item) => artifactsByType[item.type].length > 0)

  return (
    <Card
      className="run-card"
      title={
        <Space>
          {statusInfo.icon}
          <span>运行 {run.id.substring(0, 8)}...</span>
        </Space>
      }
      style={{ marginBottom: '16px' }}
    >
      {/* 状态和结果行 */}
      <Row gutter={16} style={{ marginBottom: '16px' }}>
        <Col span={8}>
          <Statistic
            title="状态"
            value={run.status}
            valueStyle={{
              color:
                run.status === RunStatus.DONE
                  ? run.result === RunResult.PASS
                    ? '#52c41a'
                    : '#ff4d4f'
                  : undefined,
            }}
          />
        </Col>
        {run.status === RunStatus.DONE && (
          <Col span={8}>
            <Statistic
              title="结果"
              value={run.result}
              valueStyle={{
                color: run.result === RunResult.PASS ? '#52c41a' : '#ff4d4f',
              }}
            />
          </Col>
        )}
        {durationMs > 0 && (
          <Col span={8}>
            <Statistic title="耗时" value={durationMs} suffix="ms" />
          </Col>
        )}
      </Row>

      {/* 失败步骤 */}
      {failedSteps.length > 0 && (
        <div style={{ marginBottom: '16px' }}>
          <h4>失败步骤</h4>
          <ul>
            {failedSteps.slice(0, 3).map((step) => (
              <li key={step.id}>
                步骤 {step.stepId}：{step.error || '失败'}
              </li>
            ))}
            {failedSteps.length > 3 && <li>... 还有 {failedSteps.length - 3} 个失败步骤</li>}
          </ul>
        </div>
      )}

      {/* 工件快捷入口 */}
      {artifactItems.length > 0 && (
        <div>
          <h4>工件</h4>
          <Space wrap>
            {artifactItems.map((item) => (
              <Button
                key={item.type}
                type="dashed"
                size="small"
                icon={item.icon}
                onClick={() => {
                  const artifacts = artifactsByType[item.type]
                  if (artifacts.length > 0) {
                    // 这里可以打开工件浏览器或下载
                    window.open(`/artifacts/${artifacts[0].id}`, '_blank')
                  }
                }}
              >
                {item.label} ({artifactsByType[item.type].length})
              </Button>
            ))}
          </Space>
        </div>
      )}
    </Card>
  )
}
