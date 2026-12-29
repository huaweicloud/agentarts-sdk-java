package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Response for listing messages. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageListResponse {
    @JsonProperty("items") private List<MessageInfo> items;
    @JsonProperty("total") private int total;
    @JsonProperty("limit") private int limit;
    @JsonProperty("offset") private int offset;
    @JsonProperty("next_cursor") private String nextCursor;
    @JsonProperty("has_more") private Boolean hasMore;

    public List<MessageInfo> getItems() { return items; }
    public int getTotal() { return total; }
    public int getLimit() { return limit; }
    public int getOffset() { return offset; }

    /** Opaque cursor for the next page; pass back as the {@code cursor} query parameter. Null when done. */
    public String getNextCursor() { return nextCursor; }

    /** Whether more data is available beyond the current page. */
    public Boolean getHasMore() { return hasMore; }
}
