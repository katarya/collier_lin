package com.lineage.model.openlineage;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * OpenLineage SchemaDatasetFacet — declares the columns of a dataset.
 * Schema: https://openlineage.io/spec/facets/1-0-2/SchemaDatasetFacet.json
 *
 * Required by Marquez to register column nodes so that column-level lineage
 * edges can be resolved and displayed in the UI.
 */
public record SchemaDatasetFacet(
        @JsonProperty("_producer") String producer,
        @JsonProperty("_schemaURL") String schemaURL,
        List<SchemaField> fields
) {}
