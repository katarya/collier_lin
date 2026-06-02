package com.lineage.model.openlineage;

import java.util.List;

/** Maps one output column to its list of source (input) fields. */
public record ColumnLineageField(List<InputField> inputFields) {}
