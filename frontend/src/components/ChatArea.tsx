import React, { useState } from 'react'
import { Empty, message } from 'antd'
import { ChatMessage, ChatSession, RunStatus, RunResult } from '../types/index.ts'
import { chatApi, runApi, projectApi } from '../api/index.ts'
import { MessageList } from './MessageList.tsx'
import { InputBox } from './InputBox.tsx'
import './ChatArea.css'

interface ChatAreaProps {
  session: ChatSession | null
  projectId: string | null
  selectedSnapshotIds?: string[]
  onMessagesChange: (messages: ChatMessage[]) => void
  onTestCaseGenerated?: (testCase: any) => void
  inputBoxRef?: React.RefObject<any>
}

export const ChatArea: React.FC<ChatAreaProps> = ({ session, projectId, selectedSnapshotIds, onMessagesChange, onTestCaseGenerated, inputBoxRef }) => {
  const [loading, setLoading] = useState(false)
  const [analyzingUrls, setAnalyzingUrls] = useState<Set<string>>(new Set())

  // 从文本中提取URL
  const extractUrls = (text: string): string[] => {
    const urlPattern = /(https?:\/\/[^\s]+)/g
    const matches = text.match(urlPattern) || []
    return matches.map(url => {
      // 移除末尾的标点符号
      return url.replace(/[.,;!?)]$/, '')
    })
  }

  // 分析消息中的URL
  const analyzeUrlsInMessage = async (text: string) => {
    const urls = extractUrls(text)
    if (urls.length === 0 || !projectId) return

    setAnalyzingUrls(new Set(urls))
    try {
      const results = await Promise.allSettled(
        urls.map(url =>
          projectApi.analyzePageSnapshot(url, projectId).catch(err => {
            console.warn(`URL分析失败: ${url}`, err)
            return null
          })
        )
      )

      const successCount = results.filter(r => r.status === 'fulfilled' && r.value !== null).length
      if (successCount > 0) {
        message.success(`已分析 ${successCount}/${urls.length} 个页面快照`)
        console.log('页面快照分析完成:', { urls: urls.length, success: successCount })
      }
    } catch (error) {
      console.error('URL分析错误:', error)
    } finally {
      setAnalyzingUrls(new Set())
    }
  }

  const handleSendMessage = async (text: string) => {
    if (!session) return

    // 检测并分析消息中的URL（异步进行，不阻塞消息发送）
    analyzeUrlsInMessage(text).catch(err => console.error('URL分析错误:', err))

    // 添加用户消息到前端显示
    const userMessage: ChatMessage = {
      id: `${Date.now()}-user`,
      role: 'user',
      content: text,
      timestamp: Date.now(),
    }

    const newMessages = [...session.messages, userMessage]
    onMessagesChange(newMessages)

    setLoading(true)

    try {
      // 当有选中的快照时，使用 chat 路径（支持快照上下文注入）
      const hasSnapshots = selectedSnapshotIds && selectedSnapshotIds.length > 0

      if (isRunCommand(text) && !hasSnapshots) {
        // 无快照的运行命令 → 走 run 路径
        if (!projectId) {
          message.error('请先选择测试项目')
          setLoading(false)
          return
        }

        try {
          const runRes = await runApi.createByIntent(text, projectId, selectedSnapshotIds)
          const runId = runRes.data.id
          const dslJson = runRes.data.dslJson

          const assistantMessage: ChatMessage = {
            id: `${Date.now()}-assistant`,
            role: 'assistant',
            content: `✅ DSL已生成\n\n我根据您的要求成功生成了测试用例DSL。您可以在下方查看、编辑并保存为正式的测试用例。`,
            timestamp: Date.now(),
            run_id: runId,
            dslJson: dslJson,
          }

          const updatedMessages = [...newMessages, assistantMessage]
          onMessagesChange(updatedMessages)

          chatApi.saveAssistantMessage(session.id, assistantMessage.content, dslJson, runId).catch(err =>
            console.error('保存助手消息失败:', err)
          )

          message.success('测试用例已生成，请查看并保存')

          if (onTestCaseGenerated && dslJson) {
            onTestCaseGenerated({
              dslJson,
              messageId: assistantMessage.id,
              testCaseName: `自动生成用例_${new Date().toLocaleTimeString()}`,
            })
          }
        } catch (error) {
          console.error('生成测试用例失败:', error)

          let errorDetails = '未知错误'
          if (error instanceof Error) {
            errorDetails = error.message
            if (errorDetails.includes('Unexpected end-of-input')) {
              errorDetails = 'DSL JSON格式不完整或不有效\n\n常见原因：\n1. 数组或对象未正确闭合\n2. JSON中存在语法错误\n3. LLM返回的JSON被截断'
            }
          }

          const errorMessage: ChatMessage = {
            id: `${Date.now()}-error`,
            role: 'assistant',
            content: `生成失败\n\n${errorDetails}\n\n建议：\n1. 检查提示词是否清晰、具体\n2. 确保LLM API Key已正确配置\n3. 如果多次失败，请查看后端日志`,
            timestamp: Date.now(),
          }

          const updatedMessages = [...newMessages, errorMessage]
          onMessagesChange(updatedMessages)

          chatApi.saveAssistantMessage(session.id, errorMessage.content).catch(err =>
            console.error('保存错误消息失败:', err)
          )

          message.error('生成失败，请查看错误信息')
        }
      } else {
        // 有快照的请求或普通对话 → 走 chat 路径（支持快照上下文）
        try {
          const chatRes = await chatApi.sendMessage(session.id, text, null, selectedSnapshotIds)
          const responseText = chatRes.data.response || '我无法处理您的请求'

          // 优先使用后端提取的 DSL，前端提取作为兜底
          const extractedDsl = chatRes.data.dslJson || extractDslFromText(responseText)

          const assistantMessage: ChatMessage = {
            id: chatRes.data.messageId || `${Date.now()}-assistant`,
            role: 'assistant',
            content: responseText,
            timestamp: Date.now(),
            dslJson: extractedDsl || undefined,
          }

          const updatedMessages = [...newMessages, assistantMessage]
          onMessagesChange(updatedMessages)

          // 如果提取到了 DSL，通知父组件
          if (extractedDsl && onTestCaseGenerated) {
            const testCaseName = chatRes.data.testCaseName || `自动生成用例_${new Date().toLocaleTimeString()}`
            onTestCaseGenerated({
              dslJson: extractedDsl,
              messageId: assistantMessage.id,
              testCaseName,
              testCaseId: chatRes.data.testCaseId,
            })
            if (chatRes.data.testCaseId) {
              message.success(`DSL 已自动保存为测试用例: ${testCaseName}`)
            } else {
              message.success('已从回复中提取到 DSL 测试用例')
            }
          }
        } catch (error) {
          console.error('对话失败:', error)
          message.error(error instanceof Error ? error.message : '对话失败')
        }
      }
    } catch (error) {
      console.error('Chat error:', error)
      message.error(error instanceof Error ? error.message : '处理失败')
    } finally {
      setLoading(false)
    }
  }

  if (!session) {
    return (
      <div className="chat-area">
        <Empty description="选择或创建一个对话开始聊天" style={{ marginTop: '80px' }} />
      </div>
    )
  }

  return (
    <div className="chat-area">
      <div className="chat-header">
        <h2>{session.title}</h2>
      </div>
      <MessageList
        messages={session.messages}
        session={session}
        projectId={projectId}
        loading={loading}
        onRefresh={() => {
          // 刷新消息列表时重新加载
          if (session) {
            chatApi.getMessages(session.id).then(res => {
              const formattedMessages = res.data.map((msg: any) => ({
                id: msg.id,
                role: msg.role,
                content: msg.content,
                timestamp: new Date(msg.createdAt).getTime(),
                run_id: msg.runId,
                dslJson: msg.dslJson,
              }))
              onMessagesChange(formattedMessages)
            })
          }
        }}
      />
      <InputBox ref={inputBoxRef} onSendMessage={handleSendMessage} loading={loading} />
    </div>
  )
}

// 判断是否是运行相关的命令
function isRunCommand(text: string): boolean {
  const runKeywords = ['运行', '执行', 'run', '生成用例并运行', '冒烟测试']
  return runKeywords.some((keyword) => text.toLowerCase().includes(keyword.toLowerCase()))
}

// 从文本中提取 DSL JSON（查找包含 steps 的 JSON 对象）
function extractDslFromText(text: string): string | null {
  try {
    // 尝试匹配 ```json ... ``` 代码块（贪婪匹配，确保捕获完整 JSON）
    const codeBlockMatch = text.match(/```(?:json)?\s*(\{[\s\S]*\})\s*```/)
    if (codeBlockMatch) {
      try {
        const json = JSON.parse(codeBlockMatch[1])
        if (json.steps && Array.isArray(json.steps) && json.steps.length > 0) {
          return codeBlockMatch[1]
        }
      } catch {
        // 代码块内容不是有效 JSON，继续尝试
      }
    }

    // 尝试匹配独立的 JSON 对象
    const jsonStart = text.indexOf('{')
    const jsonEnd = text.lastIndexOf('}')
    if (jsonStart >= 0 && jsonEnd > jsonStart) {
      const candidate = text.substring(jsonStart, jsonEnd + 1)
      try {
        const json = JSON.parse(candidate)
        if (json.steps && Array.isArray(json.steps) && json.steps.length > 0) {
          return candidate
        }
      } catch {
        // 不是有效 JSON
      }
    }
  } catch {
    // JSON 解析失败，不是有效的 DSL
  }
  return null
}
