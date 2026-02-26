package com.llm.testplatform.model;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/**
 * 导航链接数据类
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NavigationLink {
    private String id;
    private String text;
    private String href;
    private String selector;
}
