package com.llm.testplatform.mapper;

import com.llm.testplatform.model.Run;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 测试运行 Mapper
 */
@Mapper
public interface RunMapper {

    List<Run> findAll();

    Optional<Run> findById(@Param("id") String id);

    List<Run> findByProjectId(@Param("projectId") String projectId);

    List<Run> findByStatus(@Param("status") String status);

    void insert(Run run);

    void update(Run run);

    void updateStatus(@Param("id") String id, @Param("status") String status);

    void updateResult(@Param("id") String id, @Param("result") String result, @Param("summary") String summary);

    void deleteById(@Param("id") String id);
}
