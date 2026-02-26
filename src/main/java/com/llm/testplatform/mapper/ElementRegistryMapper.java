package com.llm.testplatform.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * 元素注册表 Mapper
 */
@Mapper
public interface ElementRegistryMapper {

    @Insert("INSERT INTO element_registry (id, element_id, snapshot_id, tag, role, label, input_type, " +
            "visible, required, semantic_group, locator_chain, bounding_box) " +
            "VALUES (#{id}, #{elementId}, #{snapshotId}, #{tag}, #{role}, #{label}, #{inputType}, " +
            "#{visible}, #{required}, #{semanticGroup}, CONVERT(#{locatorChain} USING utf8mb4), CONVERT(#{boundingBox} USING utf8mb4))")
    void insert(@Param("id") String id,
                @Param("elementId") String elementId,
                @Param("snapshotId") String snapshotId,
                @Param("tag") String tag,
                @Param("role") String role,
                @Param("label") String label,
                @Param("inputType") String inputType,
                @Param("visible") Boolean visible,
                @Param("required") Boolean required,
                @Param("semanticGroup") String semanticGroup,
                @Param("locatorChain") String locatorChain,
                @Param("boundingBox") String boundingBox);

    @Select("SELECT * FROM element_registry WHERE element_id = #{elementId} AND snapshot_id = #{snapshotId}")
    Map<String, Object> findByElementIdAndSnapshotId(@Param("elementId") String elementId,
                                                      @Param("snapshotId") String snapshotId);

    @Select("SELECT * FROM element_registry WHERE snapshot_id = #{snapshotId} ORDER BY element_id")
    List<Map<String, Object>> findAllBySnapshotId(@Param("snapshotId") String snapshotId);

    @Select("SELECT COUNT(*) FROM element_registry WHERE snapshot_id = #{snapshotId}")
    int countBySnapshotId(@Param("snapshotId") String snapshotId);

    @Delete("DELETE FROM element_registry WHERE snapshot_id = #{snapshotId}")
    void deleteBySnapshotId(@Param("snapshotId") String snapshotId);

    @Delete("DELETE FROM element_registry WHERE id = #{id}")
    void deleteById(@Param("id") String id);
}
