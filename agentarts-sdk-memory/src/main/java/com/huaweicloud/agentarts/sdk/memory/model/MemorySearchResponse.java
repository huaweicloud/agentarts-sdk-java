package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Response for searching memories.
 *
 * <p>Each result is typed: {@link MemorySearchResult#getRecord()} returns the
 * matched {@link MemoryInfo} and {@link MemorySearchResult#getScore()} the
 * similarity score (0.0-1.0). Use {@link #getRecords()} for just the records.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class MemorySearchResponse {
    @JsonProperty("results") private List<MemorySearchResult> results;
    @JsonProperty("total") private int total = 0;
    @JsonProperty("query") private String query;

    public List<MemorySearchResult> getResults() { return results; }
    public void setResults(List<MemorySearchResult> results) { this.results = results; }

    /** Convenience accessor: the record of each hit, or null when there are no results. */
    public List<MemoryInfo> getRecords() {
        return results == null
                ? null
                : results.stream().map(MemorySearchResult::getRecord).toList();
    }

    public int getTotal() { return total; }
    public void setTotal(int total) { this.total = total; }

    public String getQuery() { return query; }
    public void setQuery(String query) { this.query = query; }
}
