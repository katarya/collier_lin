package com.lineage.model.openlineage;

import java.util.Map;

public record Job(String namespace, String name, Map<String, Object> facets) {}
