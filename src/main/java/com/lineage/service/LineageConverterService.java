package com.lineage.service;

import com.lineage.model.collibra.CollibraEdge;
import com.lineage.model.collibra.CollibraEndpoint;
import com.lineage.model.collibra.CollibraNode;
import com.lineage.model.openlineage.*;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Converts a batch of Collibra column-level lineage edges into OpenLineage RunEvents.
 *
 * One RunEvent is produced per unique target dataset in the batch. Each RunEvent has:
 *   - exactly 1 output  (the target table)
 *   - N inputs          (only the source tables feeding that specific target)
 *
 * Keeping RunEvents small and target-scoped avoids Marquez payload size limits and
 * is the idiomatic OpenLineage pattern (one job run → one output dataset).
 *
 * Mapping:
 *   - OpenLineage namespace  = System node name  (e.g. "Denodo-Edge_System")
 *   - OpenLineage dataset    = Database.Schema.Table
 */
@Service
public class LineageConverterService {

    private static final String PRODUCER = "collibra-lineage-converter";
    private static final String COL_LINEAGE_SCHEMA =
            "https://openlineage.io/spec/facets/1-0-0/ColumnLineageDatasetFacet.json";
    private static final String SCHEMA_FACET_SCHEMA =
            "https://openlineage.io/spec/facets/1-0-2/SchemaDatasetFacet.json";
    private static final String RUN_EVENT_SCHEMA =
            "https://openlineage.io/spec/1-0-5/OpenLineage.json";

    /**
     * Converts a batch of edges into one RunEvent per unique target dataset.
     */
    public List<RunEvent> convert(List<CollibraEdge> edges) {
        Map<String, List<CollibraEdge>> byTarget = new LinkedHashMap<>();
        for (CollibraEdge edge : edges) {
            byTarget.computeIfAbsent(datasetKey(edge.trg()), k -> new ArrayList<>()).add(edge);
        }
        return byTarget.values().stream()
                .map(this::buildRunEvent)
                .collect(Collectors.toList());
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /** Builds one RunEvent for all edges sharing the same target dataset. */
    private RunEvent buildRunEvent(List<CollibraEdge> edges) {
        // Collect input datasets and their referenced columns for this target only
        Map<String, String[]> inputMeta = new LinkedHashMap<>();  // srcKey -> [namespace, name]
        Map<String, Set<String>> inputCols = new LinkedHashMap<>();

        for (CollibraEdge edge : edges) {
            String srcKey = datasetKey(edge.src());
            inputMeta.computeIfAbsent(srcKey,
                    k -> new String[]{namespace(edge.src()), datasetName(edge.src())});
            inputCols.computeIfAbsent(srcKey, k -> new LinkedHashSet<>())
                     .add(edge.src().leaf().name());
        }

        List<InputDataset> inputs = inputMeta.entrySet().stream()
                .map(e -> new InputDataset(
                        e.getValue()[0],
                        e.getValue()[1],
                        Map.of("schema", schemaFacet(inputCols.get(e.getKey())))))
                .collect(Collectors.toList());

        return new RunEvent(
                "COMPLETE",
                Instant.now().toString(),
                PRODUCER,
                RUN_EVENT_SCHEMA,
                new Run(UUID.randomUUID().toString(), Map.of()),
                new Job("collibra", "lineage-import", Map.of()),
                inputs,
                List.of(buildOutputDataset(edges))
        );
    }

    private OutputDataset buildOutputDataset(List<CollibraEdge> edges) {
        CollibraEndpoint trg = edges.get(0).trg();

        Map<String, ColumnLineageField> fields = new LinkedHashMap<>();
        for (CollibraEdge edge : edges) {
            String outputColumn = edge.trg().leaf().name();
            InputField inputField = new InputField(
                    namespace(edge.src()),
                    datasetName(edge.src()),
                    edge.src().leaf().name()
            );
            fields.computeIfAbsent(outputColumn, k -> new ColumnLineageField(new ArrayList<>()))
                    .inputFields().add(inputField);
        }

        Map<String, Object> facets = new LinkedHashMap<>();
        facets.put("schema", schemaFacet(fields.keySet()));
        facets.put("columnLineage", new ColumnLineageDatasetFacet(PRODUCER, COL_LINEAGE_SCHEMA, fields));

        return new OutputDataset(namespace(trg), datasetName(trg), facets);
    }

    private SchemaDatasetFacet schemaFacet(Collection<String> columnNames) {
        List<SchemaField> schemaFields = columnNames.stream()
                .map(name -> new SchemaField(name, null))
                .collect(Collectors.toList());
        return new SchemaDatasetFacet(PRODUCER, SCHEMA_FACET_SCHEMA, schemaFields);
    }

    private String namespace(CollibraEndpoint ep) {
        return ep.nodes().stream()
                .filter(n -> "System".equals(n.type()))
                .findFirst()
                .map(CollibraNode::name)
                .orElse("unknown");
    }

    private String datasetName(CollibraEndpoint ep) {
        return nodeNameByType(ep, "Database") + "."
             + nodeNameByType(ep, "Schema") + "."
             + ep.parent().name();
    }

    private String nodeNameByType(CollibraEndpoint ep, String type) {
        return ep.nodes().stream()
                .filter(n -> type.equals(n.type()))
                .findFirst()
                .map(CollibraNode::name)
                .orElse("");
    }

    private String datasetKey(CollibraEndpoint ep) {
        return namespace(ep) + "|" + datasetName(ep);
    }
}
