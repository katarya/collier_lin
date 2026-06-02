package com.lineage.model.openlineage;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A single field entry in a SchemaDatasetFacet. Type is optional. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SchemaField(String name, String type) {}
