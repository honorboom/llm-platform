import React, { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { SnapshotDetail } from './SnapshotDetail'
import { SnapshotCompare } from './SnapshotCompare'
import { SnapshotList } from './SnapshotList'
import { ExecutionReport } from './ExecutionReport'

export const ExecutionCenter: React.FC = () => {
  const location = useLocation()
  const navigate = useNavigate()

  const [compareSnapshots, setCompareSnapshots] = useState<{
    snapshotId?: string
    snapshotId1?: string
    snapshotId2?: string
    projectId?: string
    url?: string
  }>({})

  // 根据路由判断当前显示的页面
  const currentPage = location.pathname.split('/').pop() || 'report'

  const handleOpenSnapshots = (snapshotId: string, projectId?: string, url?: string) => {
    setCompareSnapshots({ snapshotId, projectId, url })
    navigate('/execution-center/snapshots')
  }

  const handleOpenComparison = (snapshotId: string, projectId?: string, url?: string) => {
    setCompareSnapshots((prev) => ({ ...prev, snapshotId1: snapshotId, projectId, url }))
    navigate('/execution-center/compare')
  }

  const handleCloseSnapshots = () => {
    setCompareSnapshots({})
    navigate('/execution-center/snapshots')
  }

  const handleBackToList = () => {
    setCompareSnapshots({})
  }

  // 根据当前路由渲染对应内容
  return (
    <div>
      {(currentPage === 'report' || currentPage === 'execution-center' || currentPage === '') && (
        <ExecutionReport
          onOpenSnapshots={handleOpenSnapshots}
          onOpenComparison={handleOpenComparison}
        />
      )}

      {currentPage === 'snapshots' && (
        compareSnapshots.snapshotId ? (
          <SnapshotDetail
            snapshotId={compareSnapshots.snapshotId}
            projectId={compareSnapshots.projectId}
            onClose={handleBackToList}
            onCompare={handleOpenComparison}
          />
        ) : (
          <SnapshotList
            onViewDetail={(snapshotId, projectId, url) => {
              setCompareSnapshots({ snapshotId, projectId, url })
            }}
            onCompare={(snapshotId, projectId, url) => {
              handleOpenComparison(snapshotId, projectId, url)
            }}
          />
        )
      )}

      {currentPage === 'compare' && (
        <SnapshotCompare
          projectId={compareSnapshots.projectId}
          url={compareSnapshots.url}
          snapshotId1={compareSnapshots.snapshotId1}
          snapshotId2={compareSnapshots.snapshotId2}
        />
      )}
    </div>
  )
}
