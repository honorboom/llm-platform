import React from 'react'
import { BrowserRouter as Router, Routes, Route, Navigate } from 'react-router-dom'
import { AppLayout } from './layout/Layout.tsx'
import {
  Dashboard,
  ProjectsList,
  ProjectDetail,
  TestCasesList,
  TestCaseEdit,
  RunsList,
  RunDetail,
  SystemWorkers,
  Settings,
  ExecutionCenter,
  PageSnapshots,
  RecordingsPage,
  RecordingDetail,
  XMindGenerator,
} from './pages/index.tsx'
import { Chat } from './pages/Chat.tsx'
import './App.css'

const App: React.FC = () => {
  return (
    <Router>
      <AppLayout>
        <Routes>
          <Route path="/" element={<Navigate to="/dashboard" replace />} />
          <Route path="/dashboard" element={<Dashboard />} />

          {/* Projects */}
          <Route path="/projects" element={<ProjectsList />} />
          <Route path="/projects/:id" element={<ProjectDetail />} />

          {/* Test Assets */}
          <Route path="/test-assets/testcases" element={<TestCasesList />} />
          <Route path="/test-assets/testcases/create" element={<TestCaseEdit />} />
          <Route path="/test-assets/testcases/:id/edit" element={<TestCaseEdit />} />

          {/* Runs */}
          <Route path="/runs" element={<RunsList />} />
          <Route path="/runs/:id" element={<RunDetail />} />

          {/* 运行中心 - 集成页面 */}
          <Route path="/execution-center" element={<ExecutionCenter />} />
          <Route path="/execution-center/snapshots" element={<ExecutionCenter />} />
          <Route path="/execution-center/compare" element={<ExecutionCenter />} />

          {/* Chat */}
          <Route path="/chat" element={<Chat />} />

          {/* Recordings */}
          <Route path="/recordings" element={<RecordingsPage />} />
          <Route path="/recordings/:id" element={<RecordingDetail />} />

          {/* Page Snapshots */}
          <Route path="/page-snapshots" element={<PageSnapshots />} />

          {/* XMind Generator */}
          <Route path="/xmind-generator" element={<XMindGenerator />} />

          {/* System */}
          <Route path="/system/workers" element={<SystemWorkers />} />

          {/* Settings */}
          <Route path="/settings" element={<Settings />} />
        </Routes>
      </AppLayout>
    </Router>
  )
}

export default App
