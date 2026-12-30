package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Response for {@code GET /spaces/{space_id}/profile-templates}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileTemplateListResponse {
    @JsonProperty("items") private List<ProfileTemplateSummary> items;
    @JsonProperty("size") private Integer size;
    @JsonProperty("total") private Integer total;

    public List<ProfileTemplateSummary> getItems() { return items; }
    public void setItems(List<ProfileTemplateSummary> items) { this.items = items; }

    /** Number of items on the current page. */
    public Integer getSize() { return size; }
    public void setSize(Integer size) { this.size = size; }

    /** Total number of matching templates. */
    public Integer getTotal() { return total; }
    public void setTotal(Integer total) { this.total = total; }
}
