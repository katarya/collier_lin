package com.lineage.model.collibra;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** A single column-level lineage edge from a Collibra lineage file. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CollibraEdge(CollibraEndpoint src, CollibraEndpoint trg) {}
