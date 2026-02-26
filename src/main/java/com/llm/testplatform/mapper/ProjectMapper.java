package com.llm.testplatform.mapper;

import com.llm.testplatform.model.Project;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 项目 Mapper
 */
@Mapper
public interface ProjectMapper {

    List<Project> findAll();

    Optional<Project> findById(@Param("id") String id);

    void insert(Project project);

    void update(Project project);

    void deleteById(@Param("id") String id);
}
