package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Filter for {@code GET /spaces/{space_id}/sessions/{session_id}/messages}.
 *
 * <p>Only non-null entries are sent. {@code order} accepts {@code asc|desc}
 * (server default {@code asc}); {@code sortBy} accepts {@code seq|message_time}
 * (server default {@code seq}); {@code cursor} is the opaque token returned as
 * {@code next_cursor} by the previous page.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageListFilter {
    private String order;
    private String sortBy;
    private String cursor;

    public String getOrder() { return order; }
    public void setOrder(String order) { this.order = order; }
    public MessageListFilter withOrder(String order) { this.order = order; return this; }

    public String getSortBy() { return sortBy; }
    public void setSortBy(String sortBy) { this.sortBy = sortBy; }
    public MessageListFilter withSortBy(String sortBy) { this.sortBy = sortBy; return this; }

    public String getCursor() { return cursor; }
    public void setCursor(String cursor) { this.cursor = cursor; }
    public MessageListFilter withCursor(String cursor) { this.cursor = cursor; return this; }

    /** Non-null query entries. */
    public Map<String, Object> toDict() {
        Map<String, Object> m = new HashMap<>();
        if (order != null) m.put("order", order);
        if (sortBy != null) m.put("sort_by", sortBy);
        if (cursor != null) m.put("cursor", cursor);
        return m;
    }
}
