package com.lineage.model.openlineage;

import java.util.Map;

public record Run(String runId, Map<String, Object> facets) {}
