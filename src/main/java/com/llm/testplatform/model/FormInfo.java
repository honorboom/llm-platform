package com.llm.testplatform.model;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.List;

/**
 * 表单信息数据类
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FormInfo {
    private String id;
    private String name;
    private String selector;
    private List<String> fieldIds;  // 关联的 InteractiveElement ID
    private String submitButton;
    private String method;
    private String action;
}
