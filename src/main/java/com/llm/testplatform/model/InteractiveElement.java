package com.llm.testplatform.model;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.Map;

/**
 * 交互元素数据类
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InteractiveElement {
    private String id;
    private String type;  // input, button, link, select, textarea, checkbox, radio
    private String selector;
    private String label;
    private String placeholder;
    private Boolean visible;
    private Boolean required;
    private Map<String, Object> attributes;
}
