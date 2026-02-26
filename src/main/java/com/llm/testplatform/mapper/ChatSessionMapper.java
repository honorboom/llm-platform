package com.llm.testplatform.mapper;

import com.llm.testplatform.model.ChatSession;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Optional;

/**
 * ChatSession 数据访问接口
 */
@Mapper
public interface ChatSessionMapper {

    @Insert("INSERT INTO chat_sessions (id, project_id, title, description, message_count, last_message_at, created_at, updated_at) " +
            "VALUES (#{id}, #{projectId}, #{title}, #{description}, #{messageCount}, #{lastMessageAt}, #{createdAt}, #{updatedAt})")
    void insert(ChatSession session);

    @Update("UPDATE chat_sessions SET title = #{title}, description = #{description}, message_count = #{messageCount}, " +
            "last_message_at = #{lastMessageAt}, updated_at = #{updatedAt} WHERE id = #{id}")
    void update(ChatSession session);

    @Delete("DELETE FROM chat_sessions WHERE id = #{id}")
    void deleteById(String id);

    @Select("SELECT * FROM chat_sessions WHERE id = #{id}")
    Optional<ChatSession> findById(String id);

    @Select("SELECT * FROM chat_sessions WHERE project_id = #{projectId} ORDER BY last_message_at DESC")
    List<ChatSession> findByProjectId(String projectId);

    @Select("SELECT * FROM chat_sessions ORDER BY last_message_at DESC")
    List<ChatSession> findAll();
}
