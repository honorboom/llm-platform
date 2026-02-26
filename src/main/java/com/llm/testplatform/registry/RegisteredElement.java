package com.llm.testplatform.registry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 已注册的元素实体
 *
 * 每个元素有唯一 element_id，绑定到一个 snapshot，
 * 并携带一组按优先级排序的 locator chain。
 * DSL 中通过 element_ref 引用此 ID，Runner 运行时通过 locator chain 解析为实际 Playwright locator。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class RegisteredElement {

    private String id;  // DB 主键 UUID

    /** 元素 ID：如 "el-001"，在同一 snapshot 内唯一 */
    @JsonProperty("element_id")
    private String elementId;

    /** 关联的页面快照 ID */
    @JsonProperty("snapshot_id")
    private String snapshotId;

    /** HTML 标签：input, button, select, a, textarea */
    private String tag;

    /** ARIA role：textbox, button, link, combobox */
    private String role;

    /** 元素标签/名称（人类可读） */
    private String label;

    /** input type: text, password, email, checkbox 等 */
    private String inputType;

    /** 是否可见 */
    @Builder.Default
    private Boolean visible = true;

    /** 是否必填 */
    @Builder.Default
    private Boolean required = false;

    /** 语义分组：login_form, nav_header, search_bar */
    @JsonProperty("semantic_group")
    private String semanticGroup;

    /** Locator 链（JSON 序列化存储） */
    @JsonProperty("locator_chain")
    private LocatorChain locatorChain;

    /** 边界框 */
    @JsonProperty("bounding_box")
    private String boundingBox;

    private LocalDateTime createdAt;
}
