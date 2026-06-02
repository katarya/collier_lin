package com.lineage.model.openlineage;

/** A single source column reference inside a ColumnLineage field. */
public record InputField(String namespace, String name, String field) {}
