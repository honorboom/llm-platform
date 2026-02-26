package com.llm.testplatform.mapper;

import com.llm.testplatform.model.ChatMessage;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Optional;

/**
 * ChatMessage 数据访问接口
 */
@Mapper
public interface ChatMessageMapper {

    @Insert("INSERT INTO chat_messages (id, session_id, role, content, dsl_json, run_id, testcase_id, created_at) " +
            "VALUES (#{id}, #{sessionId}, #{role}, #{content}, CONVERT(#{dslJson} USING utf8mb4), #{runId}, #{testcaseId}, #{createdAt})")
    void insert(ChatMessage message);

    @Delete("DELETE FROM chat_messages WHERE id = #{id}")
    void deleteById(String id);

    @Delete("DELETE FROM chat_messages WHERE session_id = #{sessionId}")
    void deleteBySessionId(String sessionId);

    @Select("SELECT * FROM chat_messages WHERE id = #{id}")
    Optional<ChatMessage> findById(String id);

    @Select("SELECT * FROM chat_messages WHERE session_id = #{sessionId} ORDER BY created_at ASC")
    List<ChatMessage> findBySessionId(String sessionId);

    @Select("SELECT COUNT(*) FROM chat_messages WHERE session_id = #{sessionId}")
    int countBySessionId(String sessionId);

    @Update("UPDATE chat_messages SET testcase_id = #{testcaseId} WHERE id = #{id}")
    void updateTestcaseId(@Param("id") String id, @Param("testcaseId") String testcaseId);
}
