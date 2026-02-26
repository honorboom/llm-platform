package com.llm.testplatform.mapper;

import com.llm.testplatform.model.Recording;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 录制记录 Mapper
 */
@Mapper
public interface RecordingMapper {

    List<Recording> findAll();

    Optional<Recording> findById(@Param("id") String id);

    List<Recording> findByProjectId(@Param("projectId") String projectId);

    List<Recording> findByStatus(@Param("status") String status);

    Optional<Recording> findByTestId(@Param("testId") String testId);

    List<Recording> findActiveByProjectId(@Param("projectId") String projectId);

    List<Recording> findExpired();

    void insert(Recording recording);

    void update(Recording recording);

    void updateStatus(@Param("id") String id, @Param("status") String status);

    void updateHardenResult(@Param("id") String id,
                            @Param("status") String status,
                            @Param("planIrRef") String planIrRef,
                            @Param("planIrHash") String planIrHash,
                            @Param("testId") String testId,
                            @Param("hardenDurationMs") Long hardenDurationMs);

    void deleteById(@Param("id") String id);
}
