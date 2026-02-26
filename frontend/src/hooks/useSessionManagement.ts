import { useState, useCallback, useEffect } from 'react'
import { ChatSession, ChatMessage } from '../types/index.ts'

const generateSessionId = () => `session-${Date.now()}`
const STORAGE_KEY_SESSIONS = 'chat-sessions'
const STORAGE_KEY_ACTIVE_ID = 'active-session-id'

export const useSessionManagement = () => {
  const [sessions, setSessions] = useState<ChatSession[]>(() => {
    const stored = localStorage.getItem(STORAGE_KEY_SESSIONS)
    if (stored) {
      try {
        return JSON.parse(stored)
      } catch (e) {
        console.error('Failed to parse stored sessions:', e)
      }
    }

    const initialSession: ChatSession = {
      id: generateSessionId(),
      title: '新对话',
      messages: [],
      createdAt: Date.now(),
      updatedAt: Date.now(),
    }
    return [initialSession]
  })

  const [activeSessionId, setActiveSessionId] = useState<string>(() => {
    const stored = localStorage.getItem(STORAGE_KEY_ACTIVE_ID)
    if (stored && sessions.some((s) => s.id === stored)) {
      return stored
    }
    return sessions[0]?.id || ''
  })

  // 当 sessions 改变时，保存到 localStorage
  useEffect(() => {
    localStorage.setItem(STORAGE_KEY_SESSIONS, JSON.stringify(sessions))
  }, [sessions])

  // 当 activeSessionId 改变时，保存到 localStorage
  useEffect(() => {
    if (activeSessionId) {
      localStorage.setItem(STORAGE_KEY_ACTIVE_ID, activeSessionId)
    }
  }, [activeSessionId])

  const createSession = useCallback((sessionId?: string) => {
    const newSession: ChatSession = {
      id: sessionId || generateSessionId(),
      title: `对话 ${sessions.length + 1}`,
      messages: [],
      createdAt: Date.now(),
      updatedAt: Date.now(),
    }
    setSessions((prev) => [newSession, ...prev])
    setActiveSessionId(newSession.id)
  }, [sessions.length])

  const deleteSession = useCallback((sessionId: string) => {
    setSessions((prev) => {
      const newSessions = prev.filter((s) => s.id !== sessionId)
      if (activeSessionId === sessionId && newSessions.length > 0) {
        setActiveSessionId(newSessions[0].id)
      }
      return newSessions
    })
  }, [activeSessionId])

  const renameSession = useCallback((sessionId: string, newTitle: string) => {
    setSessions((prev) =>
      prev.map((s) =>
        s.id === sessionId
          ? { ...s, title: newTitle, updatedAt: Date.now() }
          : s
      )
    )
  }, [])

  const updateMessages = useCallback((sessionId: string, messages: ChatMessage[]) => {
    setSessions((prev) =>
      prev.map((s) =>
        s.id === sessionId
          ? { ...s, messages, updatedAt: Date.now() }
          : s
      )
    )
  }, [])

  return {
    sessions,
    activeSessionId,
    setActiveSessionId,
    createSession,
    deleteSession,
    renameSession,
    updateMessages,
  }
}
