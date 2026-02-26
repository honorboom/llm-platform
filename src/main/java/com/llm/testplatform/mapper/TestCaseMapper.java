package com.llm.testplatform.mapper;

import com.llm.testplatform.model.TestCase;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

/**
 * 测试用例 Mapper
 */
@Mapper
public interface TestCaseMapper {

    List<TestCase> findAll();

    Optional<TestCase> findById(@Param("id") String id);

    List<TestCase> findByProjectId(@Param("projectId") String projectId);

    void insert(TestCase testCase);

    void update(TestCase testCase);

    void deleteById(@Param("id") String id);
}
