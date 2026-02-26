package com.llm.testplatform.mapper;

import com.llm.testplatform.model.StepResult;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 步骤结果 Mapper
 */
@Mapper
public interface StepResultMapper {

    Optional<StepResult> findById(@Param("id") String id);

    List<StepResult> findByRunId(@Param("runId") String runId);

    void insert(StepResult stepResult);

    void update(StepResult stepResult);

    void deleteById(@Param("id") String id);
}
