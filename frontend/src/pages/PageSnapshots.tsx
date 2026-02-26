import React, { useEffect, useState } from 'react'
import { Select, Empty, message, Tag, Space, Typography, Layout, Button, Tooltip } from 'antd'
import {
  ProjectOutlined,
  GlobalOutlined,
  SafetyCertificateOutlined,
  InfoCircleOutlined,
  MenuUnfoldOutlined,
  MenuFoldOutlined,
} from '@ant-design/icons'
import { SnapshotManager } from '../components'
import { projectApi } from '../api/index.ts'
import { Project } from '../types/index.ts'
import './PageSnapshots.css'

const { Sider, Content, Header } = Layout
const { Title, Text } = Typography

export const PageSnapshots: React.FC = () => {
  const [collapsed, setCollapsed] = useState(false)
  const [projects, setProjects] = useState<Project[]>([])
  const [selectedProject, setSelectedProject] = useState<string | null>(null)
  const [currentProject, setCurrentProject] = useState<Project | null>(null)
  const [loadingProjects, setLoadingProjects] = useState(true)

  // 加载项目列表
  useEffect(() => {
    const loadProjects = async () => {
      try {
        const res = await projectApi.getAll()
        setProjects(res.data)
        if (res.data.length > 0) {
          setSelectedProject(res.data[0].id)
          setCurrentProject(res.data[0])
        }
      } catch (error) {
        console.error('加载项目列表失败:', error)
        message.error('加载项目列表失败')
      } finally {
        setLoadingProjects(false)
      }
    }
    loadProjects()
  }, [])

  // 处理项目选择变更
  const handleProjectChange = (projectId: string | null) => {
    setSelectedProject(projectId)

    if (!projectId) {
      setCurrentProject(null)
      return
    }

    const project = projects.find((p) => p.id === projectId)
    setCurrentProject(project || null)
  }

  return (
    <Layout className="page-snapshots-container">
      <Sider
        theme="light"
        collapsible
        collapsed={collapsed}
        onCollapse={setCollapsed}
        width={260}
        className="page-snapshots-sidebar"
        trigger={null}
      >
        <div className="sidebar-header">
           <Button
            type="text"
            icon={collapsed ? <MenuUnfoldOutlined /> : <MenuFoldOutlined />}
            onClick={() => setCollapsed(!collapsed)}
            style={{ fontSize: '16px', width: 64, height: 64 }}
          />
          {!collapsed && <Title level={5} style={{ margin: 0, whiteSpace: 'nowrap' }}>获取快照</Title>}
        </div>
        
        <div className="sidebar-content">
          {!collapsed && (
            <Space direction="vertical" size="large" style={{ width: '100%' }}>
              <div>
                <Text type="secondary" strong style={{ fontSize: '12px', display: 'block', marginBottom: '8px' }}>
                  功能说明
                </Text>
                <div style={{ fontSize: '13px', color: '#666', lineHeight: '1.6' }}>
                  <p style={{ marginBottom: '8px' }}>在此页面中，您可以：</p>
                  <ul style={{ paddingLeft: '20px', margin: 0 }}>
                    <li>输入目标 URL 进行分析</li>
                    <li>自动提取交互元素</li>
                    <li>管理页面快照历史</li>
                    <li>查看元素详细属性</li>
                  </ul>
                </div>
              </div>

              {currentProject && (
                <div>
                   <Text type="secondary" strong style={{ fontSize: '12px', display: 'block', marginBottom: '8px' }}>
                    当前项目详情
                  </Text>
                  <Space direction="vertical" size="small" style={{ width: '100%' }}>
                     <div className="project-detail-item">
                        <GlobalOutlined style={{ marginRight: '8px', color: '#1890ff' }} />
                        <Text ellipsis style={{ maxWidth: 180 }} title={currentProject.baseUrl}>
                          {currentProject.baseUrl || '未设置 Base URL'}
                        </Text>
                     </div>
                     {currentProject.allowedDomains && currentProject.allowedDomains.length > 0 && (
                        <div className="project-detail-item">
                          <SafetyCertificateOutlined style={{ marginRight: '8px', color: '#52c41a' }} />
                          <Text ellipsis style={{ maxWidth: 180 }} title={currentProject.allowedDomains.join(', ')}>
                            {currentProject.allowedDomains.length} 个允许域名
                          </Text>
                        </div>
                     )}
                  </Space>
                </div>
              )}
            </Space>
          )}
           {collapsed && (
              <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', marginTop: '20px', gap: '20px' }}>
                 <Tooltip title="功能说明" placement="right">
                    <InfoCircleOutlined style={{ fontSize: '18px', color: '#666' }} />
                 </Tooltip>
                 {currentProject && (
                   <Tooltip title={`当前项目: ${currentProject.name}`} placement="right">
                      <ProjectOutlined style={{ fontSize: '18px', color: '#1890ff' }} />
                   </Tooltip>
                 )}
              </div>
           )}
        </div>
      </Sider>

      <Layout className="page-snapshots-main">
        <Header className="main-header">
           <div style={{ display: 'flex', alignItems: 'center' }}>
             <ProjectOutlined style={{ fontSize: '20px', marginRight: '12px', color: '#1890ff' }} />
             <Title level={4} style={{ margin: 0, marginRight: '24px' }}>
                {currentProject ? currentProject.name : '获取快照'}
             </Title>
             
             <div style={{ display: 'flex', alignItems: 'center', marginLeft: '24px' }}>
                <span style={{ fontSize: '14px', color: '#666', marginRight: '8px' }}>当前项目:</span>
                <Select
                  loading={loadingProjects}
                  value={selectedProject}
                  onChange={handleProjectChange}
                  style={{ width: 160 }}
                  placeholder="选择项目"
                  size="middle"
                  options={projects.map((p) => ({
                    label: p.name,
                    value: p.id,
                  }))}
                />
             </div>
           </div>
           
           <Space>
              {currentProject && (
                <Tag color="blue">{currentProject.baseUrl || 'No Base URL'}</Tag>
              )}
           </Space>
        </Header>

        <Content className="main-content">
          {selectedProject && currentProject ? (
            <SnapshotManager projectId={selectedProject} />
          ) : (
            <div className="empty-state">
              <Empty
                image={Empty.PRESENTED_IMAGE_SIMPLE}
                description={
                  <span style={{ fontSize: '16px', color: '#666' }}>
                    请先选择一个项目以开始分析
                  </span>
                }
              >
                 <Button type="primary" disabled>请选择项目</Button>
              </Empty>
            </div>
          )}
        </Content>
      </Layout>
    </Layout>
  )
}
