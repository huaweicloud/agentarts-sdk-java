package com.huaweicloud.agentarts.sdk.memory.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A single search hit returned by {@code POST /spaces/{space_id}/memories/search}.
 *
 * <p>Wire shape: {@code {"record": {MemoryRecord...}, "score": 0.92}}</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class MemorySearchResult {
    @JsonProperty("record") private MemoryInfo record;
    @JsonProperty("score") private Float score;

    /** The matched memory record. */
    public MemoryInfo getRecord() { return record; }
    public void setRecord(MemoryInfo record) { this.record = record; }

    /** Similarity score in the range 0.0-1.0. */
    public Float getScore() { return score; }
    public void setScore(Float score) { this.score = score; }
}
