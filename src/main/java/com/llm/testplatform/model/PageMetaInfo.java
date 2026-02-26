package com.llm.testplatform.model;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.List;
import java.util.Map;

/**
 * 页面元数据
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageMetaInfo {
    private String language;
    private Map<String, Integer> viewport;
    private List<String> scripts;
    private List<String> styles;
    private Boolean hasJavaScript;
    private Boolean isResponsive;
}
