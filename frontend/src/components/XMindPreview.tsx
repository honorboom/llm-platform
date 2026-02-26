import React from 'react'
import { Tree, Tag, Empty } from 'antd'
import type { DataNode } from 'antd/es/tree'
import { XMindTopicNode, XMindTree } from '../types/index.ts'

interface XMindPreviewProps {
  tree: XMindTree | null
  loading?: boolean
}

const priorityColors: Record<string, string> = {
  'P0': 'red',
  'P1': 'orange',
  'P2': 'blue',
  '正向': 'green',
  '反向': 'volcano',
  '边界': 'purple',
  '安全': 'magenta',
  '冒烟': 'gold',
}

/**
 * 将 XMindTopicNode 递归转换为 Ant Design Tree 的 DataNode
 */
function topicToTreeNode(topic: XMindTopicNode, keyPrefix: string): DataNode {
  const labels = topic.labels || []

  const titleContent = (
    <span>
      <span style={{ marginRight: 8 }}>{topic.title}</span>
      {labels.map((label, i) => (
        <Tag key={i} color={priorityColors[label] || 'default'} style={{ fontSize: 11 }}>
          {label}
        </Tag>
      ))}
    </span>
  )

  const children = topic.children
    ? topic.children.map((child, idx) => topicToTreeNode(child, `${keyPrefix}-${idx}`))
    : undefined

  return {
    key: keyPrefix,
    title: titleContent,
    children,
  }
}

export const XMindPreview: React.FC<XMindPreviewProps> = ({ tree, loading }) => {
  if (!tree || !tree.sheets || tree.sheets.length === 0) {
    return <Empty description="暂无预览数据" />
  }

  return (
    <div>
      {tree.summary && (
        <div style={{ marginBottom: 16, color: '#666', fontSize: 13 }}>
          模块数: {tree.summary.total_modules} | 用例数: {tree.summary.total_cases}
          {tree.summary.coverage_analysis && ` | ${tree.summary.coverage_analysis}`}
        </div>
      )}

      {tree.sheets.map((sheet, sheetIdx) => {
        const treeData = sheet.root_topic
          ? [topicToTreeNode(sheet.root_topic, `${sheetIdx}-root`)]
          : []

        return (
          <div key={sheetIdx} style={{ marginBottom: 24 }}>
            <h4 style={{ marginBottom: 8, borderBottom: '1px solid #f0f0f0', paddingBottom: 4 }}>
              {sheet.sheet_name}
            </h4>
            <Tree
              treeData={treeData}
              defaultExpandedKeys={treeData.length > 0 ? [treeData[0].key as string] : []}
              autoExpandParent
              showLine={{ showLeafIcon: false }}
              style={{ background: '#fafafa', padding: 8, borderRadius: 4 }}
            />
          </div>
        )
      })}
    </div>
  )
}
