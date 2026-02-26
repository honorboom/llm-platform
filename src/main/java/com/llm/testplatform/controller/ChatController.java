package com.llm.testplatform.controller;

import com.llm.testplatform.service.ChatService;
import com.llm.testplatform.service.ChatContextService;
import com.llm.testplatform.service.TestCaseSaveService;
import com.llm.testplatform.model.ChatSession;
import com.llm.testplatform.model.ChatMessage;
import com.llm.testplatform.model.TestCase;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 对话 API 控制器
 */
@RestController
@RequestMapping("/api/chat")
@Slf4j
public class ChatController {

    private final ChatService chatService;
    private final ChatContextService chatContextService;
    private final TestCaseSaveService testCaseSaveService;

    public ChatController(ChatService chatService, ChatContextService chatContextService,
                         TestCaseSaveService testCaseSaveService) {
        this.chatService = chatService;
        this.chatContextService = chatContextService;
        this.testCaseSaveService = testCaseSaveService;
    }

    /**
     * 创建新的对话会话
     */
    @PostMapping("/sessions")
    public ResponseEntity<?> createSession(@RequestBody Map<String, String> request) {
        try {
            String projectId = request.get("projectId");
            String title = request.get("title");
            String description = request.get("description");

            if (projectId == null || projectId.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }

            ChatSession session = chatService.createSession(projectId, title, description);
            log.info("创建对话会话: sessionId={}", session.getId());
            return ResponseEntity.status(HttpStatus.CREATED).body(session);
        } catch (Exception e) {
            log.error("创建对话会话异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取所有会话（按项目分类）
     */
    @GetMapping("/sessions")
    public ResponseEntity<?> getSessions(@RequestParam(required = false) String projectId) {
        try {
            List<ChatSession> sessions;
            if (projectId != null && !projectId.isEmpty()) {
                sessions = chatService.getSessionsByProjectId(projectId);
                log.info("获取项目会话: projectId={}, 共 {} 个", projectId, sessions.size());
            } else {
                sessions = chatService.getAllSessions();
                log.info("获取所有会话: 共 {} 个", sessions.size());
            }
            return ResponseEntity.ok(sessions);
        } catch (Exception e) {
            log.error("获取会话列表异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取单个会话的详情
     */
    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<?> getSession(@PathVariable String sessionId) {
        try {
            Optional<ChatSession> sessionOpt = chatService.getSessionById(sessionId);
            if (sessionOpt.isPresent()) {
                return ResponseEntity.ok(sessionOpt.get());
            } else {
                return ResponseEntity.notFound().build();
            }
        } catch (Exception e) {
            log.error("获取会话详情异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取会话的所有消息
     */
    @GetMapping("/sessions/{sessionId}/messages")
    public ResponseEntity<?> getMessages(@PathVariable String sessionId) {
        try {
            List<ChatMessage> messages = chatService.getMessagesBySessionId(sessionId);
            log.info("获取会话消息: sessionId={}, 共 {} 条", sessionId, messages.size());
            return ResponseEntity.ok(messages);
        } catch (Exception e) {
            log.error("获取会话消息异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 添加消息到会话
     */
    @PostMapping("/sessions/{sessionId}/messages")
    public ResponseEntity<?> addMessage(@PathVariable String sessionId, @RequestBody Map<String, String> request) {
        try {
            String role = request.get("role"); // user, assistant
            String content = request.get("content");
            String dslJson = request.get("dslJson");
            String runId = request.get("runId");
            String testcaseId = request.get("testcaseId");

            if (role == null || content == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "role 和 content 不能为空"));
            }

            ChatMessage message = chatService.addMessage(sessionId, role, content, dslJson, runId, testcaseId);
            log.info("添加消息: sessionId={}, messageId={}", sessionId, message.getId());
            return ResponseEntity.status(HttpStatus.CREATED).body(message);
        } catch (Exception e) {
            log.error("添加消息异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 发送消息并获取 AI 回复（带上下文记忆）
     */
    @PostMapping("/sessions/{sessionId}/send")
    public ResponseEntity<?> sendMessage(@PathVariable String sessionId, @RequestBody Map<String, Object> request) {
        try {
            String userMessage = (String) request.get("message");
            String testUrl = (String) request.get("testUrl");

            @SuppressWarnings("unchecked")
            List<String> snapshotIds = (List<String>) request.get("snapshotIds");

            if (userMessage == null || userMessage.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "消息内容不能为空"));
            }

            Map<String, Object> result = chatContextService.sendMessage(sessionId, userMessage, testUrl, snapshotIds);
            log.info("消息已发送并获得回复: sessionId={}", sessionId);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("发送消息异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取会话的上下文信息（Token 使用量等）
     */
    @GetMapping("/sessions/{sessionId}/context")
    public ResponseEntity<?> getContextInfo(@PathVariable String sessionId) {
        try {
            Map<String, Object> info = chatContextService.getContextInfo(sessionId);
            log.info("获取会话上下文信息: sessionId={}", sessionId);
            return ResponseEntity.ok(info);
        } catch (Exception e) {
            log.error("获取上下文信息异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 清空会话消息（保留会话，删除所有消息）
     */
    @DeleteMapping("/sessions/{sessionId}/messages")
    public ResponseEntity<?> clearMessages(@PathVariable String sessionId) {
        try {
            chatContextService.clearSessionMessages(sessionId);
            log.info("清空会话消息: sessionId={}", sessionId);
            return ResponseEntity.ok(Map.of("message", "会话消息已清空"));
        } catch (Exception e) {
            log.error("清空会话消息异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 更新会话标题
     */
    @PutMapping("/sessions/{sessionId}")
    public ResponseEntity<?> updateSession(@PathVariable String sessionId, @RequestBody Map<String, String> request) {
        try {
            String title = request.get("title");
            if (title != null && !title.isEmpty()) {
                chatService.updateSessionTitle(sessionId, title);
                log.info("更新会话标题: sessionId={}", sessionId);
            }
            return ResponseEntity.ok(Map.of("message", "会话已更新"));
        } catch (Exception e) {
            log.error("更新会话异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 删除单条消息
     */
    @DeleteMapping("/messages/{messageId}")
    public ResponseEntity<?> deleteMessage(@PathVariable String messageId) {
        try {
            chatService.deleteMessage(messageId);
            log.info("删除消息: messageId={}", messageId);
            return ResponseEntity.ok(Map.of("message", "消息已删除"));
        } catch (Exception e) {
            log.error("删除消息异常: messageId={}", messageId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 删除整个会话（级联删除所有消息）
     */
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<?> deleteSession(@PathVariable String sessionId) {
        try {
            chatService.deleteSession(sessionId);
            log.info("删除对话会话: sessionId={}", sessionId);
            return ResponseEntity.ok(Map.of("message", "对话会话已删除"));
        } catch (Exception e) {
            log.error("删除对话会话异常: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 从消息中提取DSL并保存为测试用例
     * 支持使用手动编辑后的DSL
     * POST /api/chat/messages/{messageId}/save-as-testcase
     */
    @PostMapping("/messages/{messageId}/save-as-testcase")
    public ResponseEntity<?> saveMessageAstestcase(@PathVariable String messageId, @RequestBody Map<String, String> request) {
        try {
            String projectId = request.get("projectId");
            String testCaseName = request.get("testCaseName");
            String dslJson = request.get("dslJson"); // 支持手动编辑的DSL

            if (projectId == null || projectId.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }

            if (testCaseName == null || testCaseName.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "testCaseName 不能为空"));
            }

            TestCase testCase;

            // 如果提供了编辑后的DSL，直接使用；否则从消息中提取
            if (dslJson != null && !dslJson.isEmpty()) {
                log.info("使用用户编辑的DSL保存测试用例: messageId={}, testCaseName={}", messageId, testCaseName);
                testCase = testCaseSaveService.saveDslAsTestCase(projectId, testCaseName, dslJson, messageId);
            } else {
                log.info("从消息中提取DSL并保存测试用例: messageId={}, testCaseName={}", messageId, testCaseName);
                testCase = testCaseSaveService.extractAndSaveDslFromMessage(messageId, projectId, testCaseName);
            }

            log.info("DSL 已保存为测试用例: testCaseId={}, name={}, messageId={}", testCase.getId(), testCaseName, messageId);

            return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "testCaseId", testCase.getId(),
                "name", testCase.getName(),
                "projectId", testCase.getProjectId(),
                "createdAt", testCase.getCreatedAt(),
                "message", "测试用例已保存成功"
            ));
        } catch (Exception e) {
            log.error("保存测试用例失败: messageId={}", messageId, e);
            return ResponseEntity.badRequest().body(Map.of(
                "error", e.getMessage(),
                "suggestion", "请检查DSL格式是否正确，确保JSON能被正确解析"
            ));
        }
    }

    /**
     * 从对话会话中自动提取所有DSL并保存为测试用例
     * POST /api/chat/sessions/{sessionId}/auto-save-testcases
     */
    @PostMapping("/sessions/{sessionId}/auto-save-testcases")
    public ResponseEntity<?> autoSaveTestcases(@PathVariable String sessionId, @RequestBody Map<String, String> request) {
        try {
            String projectId = request.get("projectId");

            if (projectId == null || projectId.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }

            var testCases = testCaseSaveService.autoSaveDslFromSession(sessionId, projectId);
            log.info("自动保存测试用例: sessionId={}, projectId={}, count={}", sessionId, projectId, testCases.size());

            return ResponseEntity.ok(Map.of(
                "sessionId", sessionId,
                "projectId", projectId,
                "savedCount", testCases.size(),
                "testCases", testCases.stream().map(tc -> Map.of(
                    "testCaseId", tc.getId(),
                    "name", tc.getName(),
                    "createdAt", tc.getCreatedAt()
                )).toList(),
                "message", "已保存 " + testCases.size() + " 个测试用例"
            ));
        } catch (Exception e) {
            log.error("自动保存测试用例失败: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 批量保存多个测试用例
     * POST /api/chat/sessions/{sessionId}/batch-save-testcases
     */
    @PostMapping("/sessions/{sessionId}/batch-save-testcases")
    public ResponseEntity<?> batchSaveTestcases(@PathVariable String sessionId, @RequestBody Map<String, Object> request) {
        try {
            String projectId = (String) request.get("projectId");
            @SuppressWarnings("unchecked")
            List<Map<String, String>> testCases = (List<Map<String, String>>) request.get("testCases");

            if (projectId == null || projectId.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }

            if (testCases == null || testCases.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of(
                    "savedCount", 0,
                    "failedCount", 0,
                    "message", "没有要保存的测试用例"
                ));
            }

            List<TestCase> savedCases = new java.util.ArrayList<>();
            List<Map<String, String>> failedCases = new java.util.ArrayList<>();

            int index = 1;
            for (Map<String, String> testCaseData : testCases) {
                try {
                    String dslJson = testCaseData.get("dslJson");
                    String messageId = testCaseData.get("messageId");
                    String testCaseName = testCaseData.getOrDefault("testCaseName", "批量保存用例_" + index);

                    if (dslJson == null || dslJson.isEmpty()) {
                        failedCases.add(Map.of(
                            "index", String.valueOf(index),
                            "name", testCaseName,
                            "error", "dslJson 不能为空"
                        ));
                        index++;
                        continue;
                    }

                    // 保存测试用例
                    TestCase savedCase = testCaseSaveService.saveDslAsTestCase(
                        projectId, testCaseName, dslJson, messageId
                    );
                    savedCases.add(savedCase);
                    log.info("批量保存测试用例成功: testCaseId={}, name={}", savedCase.getId(), testCaseName);
                } catch (Exception e) {
                    log.warn("保存测试用例失败（索引 {}）: {}", index, e.getMessage());
                    failedCases.add(Map.of(
                        "index", String.valueOf(index),
                        "name", testCaseData.getOrDefault("testCaseName", "未知"),
                        "error", e.getMessage()
                    ));
                }
                index++;
            }

            log.info("批量保存完成: sessionId={}, projectId={}, 成功={}, 失败={}",
                sessionId, projectId, savedCases.size(), failedCases.size());

            return ResponseEntity.ok(Map.of(
                "sessionId", sessionId,
                "projectId", projectId,
                "savedCount", savedCases.size(),
                "failedCount", failedCases.size(),
                "savedTestCases", savedCases.stream().map(tc -> Map.of(
                    "testCaseId", tc.getId(),
                    "name", tc.getName(),
                    "createdAt", tc.getCreatedAt()
                )).toList(),
                "failedCases", failedCases,
                "message", "已保存 " + savedCases.size() + " 个测试用例，失败 " + failedCases.size() + " 个"
            ));
        } catch (Exception e) {
            log.error("批量保存测试用例失败: sessionId={}", sessionId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 检查消息是否包含可保存的DSL
     * GET /api/chat/messages/{messageId}/has-dsl
     */
    @GetMapping("/messages/{messageId}/has-dsl")
    public ResponseEntity<?> checkMessageDsl(@PathVariable String messageId) {
        try {
            // 从chatService获取所有会话消息，然后查找
            List<ChatMessage> allMessages = null;
            for (ChatSession session : chatService.getAllSessions()) {
                List<ChatMessage> messages = chatService.getMessagesBySessionId(session.getId());
                for (ChatMessage msg : messages) {
                    if (messageId.equals(msg.getId())) {
                        ChatMessage message = msg;
                        boolean hasDsl = testCaseSaveService.containsDsl(message.getContent()) ||
                                        (message.getDslJson() != null && !message.getDslJson().isEmpty());

                        return ResponseEntity.ok(Map.of(
                            "messageId", messageId,
                            "hasDsl", hasDsl,
                            "role", message.getRole(),
                            "message", hasDsl ? "消息中包含可保存的 DSL" : "消息中不包含 DSL"
                        ));
                    }
                }
            }

            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            log.error("检查消息DSL失败: messageId={}", messageId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
