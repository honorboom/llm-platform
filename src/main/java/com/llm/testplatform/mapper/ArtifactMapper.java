package com.llm.testplatform.mapper;

import com.llm.testplatform.model.Artifact;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 工件 Mapper
 */
@Mapper
public interface ArtifactMapper {

    Optional<Artifact> findById(@Param("id") String id);

    List<Artifact> findByRunId(@Param("runId") String runId);

    void insert(Artifact artifact);

    void update(Artifact artifact);

    void deleteById(@Param("id") String id);
}
