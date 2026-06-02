package com.lineage.model.collibra;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CollibraEndpoint(List<CollibraNode> nodes, CollibraNode parent, CollibraNode leaf) {}
