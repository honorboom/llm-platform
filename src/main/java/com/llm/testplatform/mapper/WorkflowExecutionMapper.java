package com.llm.testplatform.mapper;

import org.apache.ibatis.annotations.*;

import java.util.Map;
import java.util.Optional;

/**
 * Workflow 执行记录 Mapper
 */
@Mapper
public interface WorkflowExecutionMapper {

    @Insert("INSERT INTO workflow_executions (id, project_id, run_id, workflow_dsl_hash, unified_dsl_json, " +
            "status, total_stages) " +
            "VALUES (#{id}, #{projectId}, #{runId}, #{dslHash}, CONVERT(#{dslJson} USING utf8mb4), #{status}, #{totalStages})")
    void insert(@Param("id") String id,
                @Param("projectId") String projectId,
                @Param("runId") String runId,
                @Param("dslHash") String dslHash,
                @Param("dslJson") String dslJson,
                @Param("status") String status,
                @Param("totalStages") int totalStages);

    @Select("SELECT * FROM workflow_executions WHERE id = #{id}")
    Map<String, Object> findById(@Param("id") String id);

    @Update("UPDATE workflow_executions SET status = #{status}, current_stage = #{currentStage}, " +
            "completed_stages = #{completedStages}, stage_results = CONVERT(#{stageResults} USING utf8mb4), " +
            "variables_snapshot = CONVERT(#{variablesSnapshot} USING utf8mb4), updated_at = NOW() " +
            "WHERE id = #{id}")
    void updateProgress(@Param("id") String id,
                        @Param("status") String status,
                        @Param("currentStage") String currentStage,
                        @Param("completedStages") int completedStages,
                        @Param("stageResults") String stageResults,
                        @Param("variablesSnapshot") String variablesSnapshot);

    @Update("UPDATE workflow_executions SET status = #{status}, completed_at = NOW(), " +
            "stage_results = CONVERT(#{stageResults} USING utf8mb4), updated_at = NOW() WHERE id = #{id}")
    void complete(@Param("id") String id,
                  @Param("status") String status,
                  @Param("stageResults") String stageResults);

    @Update("UPDATE workflow_executions SET started_at = NOW(), status = 'RUNNING', updated_at = NOW() WHERE id = #{id}")
    void markStarted(@Param("id") String id);
}
