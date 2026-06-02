package com.lineage.model.openlineage;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * OpenLineage ColumnLineageDatasetFacet.
 * Schema: https://openlineage.io/spec/facets/1-0-0/ColumnLineageDatasetFacet.json
 */
public record ColumnLineageDatasetFacet(
        @JsonProperty("_producer") String producer,
        @JsonProperty("_schemaURL") String schemaURL,
        Map<String, ColumnLineageField> fields
) {}
