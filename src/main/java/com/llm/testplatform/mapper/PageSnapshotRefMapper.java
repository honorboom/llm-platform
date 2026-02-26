package com.llm.testplatform.mapper;

import com.llm.testplatform.model.PageSnapshotRef;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Optional;

/**
 * PageSnapshotRef 数据访问接口
 */
@Mapper
public interface PageSnapshotRefMapper {

    @Insert("INSERT INTO page_snapshot_refs (id, snapshot_id, chat_message_id, run_id, testcase_id, ref_type, element_ids, created_at) " +
            "VALUES (#{id}, #{snapshotId}, #{chatMessageId}, #{runId}, #{testcaseId}, #{refType}, #{elementIds}, #{createdAt})")
    void insert(PageSnapshotRef ref);

    @Delete("DELETE FROM page_snapshot_refs WHERE id = #{id}")
    void deleteById(String id);

    @Select("SELECT * FROM page_snapshot_refs WHERE id = #{id}")
    Optional<PageSnapshotRef> findById(String id);

    @Select("SELECT * FROM page_snapshot_refs WHERE snapshot_id = #{snapshotId} ORDER BY created_at DESC")
    List<PageSnapshotRef> findBySnapshotId(String snapshotId);

    @Select("SELECT * FROM page_snapshot_refs WHERE chat_message_id = #{chatMessageId} ORDER BY created_at DESC")
    List<PageSnapshotRef> findByChatMessageId(String chatMessageId);

    @Select("SELECT * FROM page_snapshot_refs WHERE run_id = #{runId} ORDER BY created_at DESC")
    List<PageSnapshotRef> findByRunId(String runId);

    @Select("SELECT * FROM page_snapshot_refs WHERE testcase_id = #{testcaseId} ORDER BY created_at DESC")
    List<PageSnapshotRef> findByTestcaseId(String testcaseId);

    @Delete("DELETE FROM page_snapshot_refs WHERE snapshot_id = #{snapshotId}")
    void deleteBySnapshotId(String snapshotId);

    @Delete("DELETE FROM page_snapshot_refs WHERE run_id = #{runId}")
    void deleteByRunId(String runId);

    @Select("SELECT COUNT(*) FROM page_snapshot_refs WHERE snapshot_id = #{snapshotId}")
    int countBySnapshotId(String snapshotId);
}
