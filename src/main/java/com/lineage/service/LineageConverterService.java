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
 * Converts a list of Collibra column-level lineage edges into a single OpenLineage RunEvent.
 *
 * Mapping strategy:
 *   - OpenLineage namespace  = System node name  (e.g. "Denodo-Edge_System")
 *   - OpenLineage dataset    = Database.Schema.Table
 *   - Edges are grouped by target dataset; each target becomes one OutputDataset with:
 *       • schema facet        — declares the output columns (required by Marquez for column nodes)
 *       • columnLineage facet — maps each output column to its source column(s)
 *   - Unique source datasets become InputDatasets each with a schema facet listing the
 *     columns actually referenced by the lineage mappings.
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

    public RunEvent convert(List<CollibraEdge> edges) {
        // srcKey -> [namespace, name]
        Map<String, String[]> inputMeta = new LinkedHashMap<>();
        // srcKey -> set of column names referenced by lineage mappings
        Map<String, Set<String>> inputCols = new LinkedHashMap<>();
        // trgKey -> edges that write to that target dataset
        Map<String, List<CollibraEdge>> byTarget = new LinkedHashMap<>();

        for (CollibraEdge edge : edges) {
            byTarget.computeIfAbsent(datasetKey(edge.trg()), k -> new ArrayList<>()).add(edge);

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

        List<OutputDataset> outputs = byTarget.values().stream()
                .map(this::buildOutputDataset)
                .collect(Collectors.toList());

        return new RunEvent(
                "COMPLETE",
                Instant.now().toString(),
                PRODUCER,
                RUN_EVENT_SCHEMA,
                new Run(UUID.randomUUID().toString(), Map.of()),
                new Job("collibra", "lineage-import", Map.of()),
                inputs,
                outputs
        );
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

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

        // Both facets required: schema registers column nodes, columnLineage connects them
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

    /** System node name → OpenLineage namespace. */
    private String namespace(CollibraEndpoint ep) {
        return ep.nodes().stream()
                .filter(n -> "System".equals(n.type()))
                .findFirst()
                .map(CollibraNode::name)
                .orElse("unknown");
    }

    /** Database.Schema.Table → OpenLineage dataset name. */
    private String datasetName(CollibraEndpoint ep) {
        String db     = nodeNameByType(ep, "Database");
        String schema = nodeNameByType(ep, "Schema");
        String table  = ep.parent().name();
        return db + "." + schema + "." + table;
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
