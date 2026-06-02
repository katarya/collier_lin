package com.lineage.model.openlineage;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Top-level OpenLineage RunEvent.
 * Schema: https://openlineage.io/spec/1-0-5/OpenLineage.json
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunEvent(
        String eventType,
        String eventTime,
        String producer,
        @JsonProperty("schemaURL") String schemaURL,
        Run run,
        Job job,
        List<InputDataset> inputs,
        List<OutputDataset> outputs
) {}
