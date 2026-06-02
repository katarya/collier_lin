package com.lineage.model.openlineage;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record OutputDataset(String namespace, String name, Map<String, Object> facets) {}
