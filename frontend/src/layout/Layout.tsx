import React, { useState } from 'react'
import { Layout, Menu, MenuProps } from 'antd'
import {
  DashboardOutlined,
  FileTextOutlined,
  DatabaseOutlined,
  PlayCircleOutlined,
  MessageOutlined,
  SettingOutlined,
  FileZipOutlined,
  EditOutlined,
  BgColorsOutlined,
  CameraOutlined,
  VideoCameraOutlined,
  ApartmentOutlined,
} from '@ant-design/icons'
import { useNavigate, useLocation } from 'react-router-dom'
import './Layout.css'

interface LayoutProps {
  children?: React.ReactNode
}

type MenuItem = Required<MenuProps>['items'][number]

const createMenuItem = (label: string, key: string, icon?: React.ReactNode, children?: MenuItem[]): MenuItem => {
  return {
    key,
    icon,
    label,
    children,
  } as MenuItem
}

export const AppLayout: React.FC<LayoutProps> = ({ children }) => {
  const navigate = useNavigate()
  const location = useLocation()
  const [collapsed, setCollapsed] = useState(false)

  const menuItems: MenuItem[] = [
    createMenuItem('仪表盘', '/dashboard', <DashboardOutlined />),
    createMenuItem('项目', '/projects', <FileTextOutlined />),
    createMenuItem('测试资产', '/test-assets', <DatabaseOutlined />, [
      createMenuItem('测试用例', '/test-assets/testcases'),
      // createMenuItem('契约/Schema', '/test-assets/schemas'),
      // createMenuItem('选择器规范', '/test-assets/selectors'),
    ]),
    createMenuItem('运行中心', '/execution-center', <PlayCircleOutlined />, [
      createMenuItem('测试报告', '/execution-center'),
      createMenuItem('运行详情', '/runs'),
      createMenuItem('录制管理', '/recordings'),
      createMenuItem('页面快照', '/execution-center/snapshots'),
      createMenuItem('快照对比', '/execution-center/compare'),
    ]),
    // createMenuItem('证据库', '/artifacts', <FileZipOutlined />),
    createMenuItem('对话测试', '/chat', <MessageOutlined />),
    createMenuItem('获取快照', '/page-snapshots', <CameraOutlined />),
    createMenuItem('XMind 用例生成', '/xmind-generator', <ApartmentOutlined />),
    // createMenuItem('提示词工作室', '/prompt-studio', <EditOutlined />, [
    //   createMenuItem('提示词模板', '/prompt-studio/prompts'),
    //   createMenuItem('LLM设置', '/prompt-studio/llm-settings'),
    // ]),
    createMenuItem('系统运维', '/system', <SettingOutlined />, [
      createMenuItem('执行器与队列', '/system/workers'),
      createMenuItem('系统设置', '/settings'),
      // createMenuItem('审计日志', '/system/audit-logs'),
    ]),
  ]

  const handleMenuClick: MenuProps['onClick'] = (e) => {
    navigate(e.key)
  }

  // 获取当前选中的菜单 key
  const getSelectedKey = () => {
    const path = location.pathname
    // 如果路径匹配二级菜单，返回二级菜单的 key
    if (path.startsWith('/test-assets')) {
      return '/test-assets/testcases'
    }
    if (path.startsWith('/execution-center')) {
      return path // 使用完整路径，如 /execution-center, /execution-center/snapshots 等
    }
    if (path.startsWith('/runs')) {
      return '/runs'
    }
    if (path.startsWith('/recordings')) {
      return '/recordings'
    }
    if (path === '/settings') {
      return '/settings' // 系统设置菜单
    }
    if (path.startsWith('/system')) {
      return '/system/workers'
    }
    // 否则精确匹配
    return menuItems.find((item) => item?.key === path)?.key || '/dashboard'
  }

  // 获取打开的父级菜单
  const getOpenKeys = () => {
    const path = location.pathname
    if (path.startsWith('/test-assets')) {
      return ['/test-assets']
    }
    if (path.startsWith('/execution-center') || path.startsWith('/runs') || path.startsWith('/recordings')) {
      return ['/execution-center']
    }
    if (path === '/settings' || path.startsWith('/system')) {
      return ['/system']
    }
    return []
  }

  return (
    <Layout style={{ height: '100vh' }}>
      <Layout.Sider
        collapsed={collapsed}
        onCollapse={(value) => setCollapsed(value)}
        trigger={null}
        width={250}
        style={{ overflow: 'auto', height: '100vh', position: 'fixed', left: 0, top: 0, bottom: 0, zIndex: 100 }}
        theme="dark"
      >
        <div className="logo">
          <span className="logo-text">{!collapsed ? 'LLM 测试平台' : 'LLM'}</span>
        </div>
        <Menu
          theme="dark"
          mode="inline"
          selectedKeys={[getSelectedKey() as string]}
          defaultOpenKeys={getOpenKeys()}
          items={menuItems}
          onClick={handleMenuClick}
        />
      </Layout.Sider>

      <Layout style={{ marginLeft: collapsed ? 80 : 250, transition: 'all 0.2s' }}>
        <Layout.Content style={{ overflow: 'auto', padding: '24px', minHeight: '100vh' }}>
          {children}
        </Layout.Content>
      </Layout>
    </Layout>
  )
}

