package com.llm.testplatform.mapper;

import com.llm.testplatform.model.PageSnapshot;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Optional;

/**
 * PageSnapshot 数据访问接口
 */
@Mapper
public interface PageSnapshotMapper {

    @Insert("INSERT INTO page_snapshots (id, project_id, session_id, url, url_hash, title, description, " +
            "page_structure, interactive_elements, forms, navigation_links, meta_info, analysis_status, " +
            "analysis_error, analysis_timestamp, version, is_latest, total_elements, form_count, link_count, " +
            "used_in_scripts, last_used_at, screenshot_path, created_at, updated_at) " +
            "VALUES (#{id}, #{projectId}, #{sessionId}, #{url}, #{urlHash}, #{title}, #{description}, " +
            "#{pageStructure}, #{interactiveElements}, #{forms}, #{navigationLinks}, #{metaInfo}, " +
            "#{analysisStatus}, #{analysisError}, #{analysisTimestamp}, #{version}, #{isLatest}, " +
            "#{totalElements}, #{formCount}, #{linkCount}, #{usedInScripts}, #{lastUsedAt}, " +
            "#{screenshotPath}, #{createdAt}, #{updatedAt})")
    void insert(PageSnapshot snapshot);

    @Update("UPDATE page_snapshots SET project_id=#{projectId}, session_id=#{sessionId}, url=#{url}, " +
            "url_hash=#{urlHash}, title=#{title}, description=#{description}, page_structure=#{pageStructure}, " +
            "interactive_elements=#{interactiveElements}, forms=#{forms}, navigation_links=#{navigationLinks}, " +
            "meta_info=#{metaInfo}, analysis_status=#{analysisStatus}, analysis_error=#{analysisError}, " +
            "analysis_timestamp=#{analysisTimestamp}, version=#{version}, is_latest=#{isLatest}, " +
            "total_elements=#{totalElements}, form_count=#{formCount}, link_count=#{linkCount}, " +
            "used_in_scripts=#{usedInScripts}, last_used_at=#{lastUsedAt}, screenshot_path=#{screenshotPath}, " +
            "updated_at=#{updatedAt} " +
            "WHERE id=#{id}")
    void update(PageSnapshot snapshot);

    @Delete("DELETE FROM page_snapshots WHERE id = #{id}")
    void deleteById(String id);

    @Select("SELECT * FROM page_snapshots WHERE id = #{id}")
    Optional<PageSnapshot> findById(String id);

    @Select("SELECT * FROM page_snapshots WHERE url_hash = #{urlHash} AND is_latest = true")
    Optional<PageSnapshot> findLatestByUrlHash(String urlHash);

    @Select("SELECT * FROM page_snapshots WHERE project_id = #{projectId} AND is_latest = true ORDER BY created_at DESC")
    List<PageSnapshot> findByProjectId(String projectId);

    @Select("SELECT * FROM page_snapshots WHERE session_id = #{sessionId} AND is_latest = true ORDER BY created_at DESC")
    List<PageSnapshot> findBySessionId(String sessionId);

    @Select("SELECT * FROM page_snapshots WHERE url_hash = #{urlHash} ORDER BY created_at DESC")
    List<PageSnapshot> findAllVersionsByUrlHash(String urlHash);

    @Update("UPDATE page_snapshots SET is_latest = false WHERE url_hash = #{urlHash} AND id != #{id}")
    void markOthersAsOld(String urlHash, String id);

    @Update("UPDATE page_snapshots SET used_in_scripts = used_in_scripts + 1, last_used_at = #{lastUsedAt} WHERE id = #{id}")
    void incrementUsageCount(String id, java.time.LocalDateTime lastUsedAt);

    @Select("SELECT COUNT(*) FROM page_snapshots WHERE project_id = #{projectId}")
    int countByProjectId(String projectId);

    @Select("SELECT COUNT(*) FROM page_snapshots WHERE session_id = #{sessionId}")
    int countBySessionId(String sessionId);

    @Select("SELECT * FROM page_snapshots WHERE is_latest = true ORDER BY created_at DESC")
    List<PageSnapshot> findAll();
}
