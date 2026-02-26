package com.llm.testplatform.mapper;

import com.llm.testplatform.model.XMindTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * XMind 生成任务数据访问
 */
@Mapper
public interface XMindTaskMapper {

    void insert(XMindTask task);

    void update(XMindTask task);

    Optional<XMindTask> findById(@Param("id") String id);

    List<XMindTask> findByProjectId(@Param("projectId") String projectId);

    void deleteById(@Param("id") String id);
}
