package com.llm.testplatform.model;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDateTime;

/**
 * 页面快照引用关系
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageSnapshotRef {
    private String id;
    private String snapshotId;
    private String chatMessageId;
    private String runId;
    private String testcaseId;
    private String refType;  // message, run, testcase
    private String elementIds;  // JSON 数组
    private LocalDateTime createdAt;
}
