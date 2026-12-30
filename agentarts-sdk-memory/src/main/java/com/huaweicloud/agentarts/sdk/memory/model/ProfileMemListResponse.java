package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Response for {@code GET /spaces/{space_id}/profiles}. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProfileMemListResponse {
    @JsonProperty("items") private List<ProfileMemInfo> items;
    @JsonProperty("size") private Integer size;
    @JsonProperty("total") private Integer total;

    public List<ProfileMemInfo> getItems() { return items; }
    public void setItems(List<ProfileMemInfo> items) { this.items = items; }

    /** Number of items on the current page. */
    public Integer getSize() { return size; }
    public void setSize(Integer size) { this.size = size; }

    /** Total number of matching profiles; each locator key counts once. */
    public Integer getTotal() { return total; }
    public void setTotal(Integer total) { this.total = total; }
}
