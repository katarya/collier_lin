package com.lineage.service;

import com.lineage.model.collibra.CollibraEdge;
import com.lineage.model.collibra.CollibraEndpoint;
import com.lineage.model.collibra.CollibraNode;
import io.openlineage.client.OpenLineage;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Converts a batch of Collibra column-level lineage edges into OpenLineage RunEvents.
 *
 * Events are built with the official OpenLineage Java client ({@code io.openlineage:openlineage-java}),
 * so the emitted JSON always matches the OpenLineage spec the client was generated from — including the
 * correct {@code producer} and {@code schemaURL} values that Marquez validates against.
 *
 * One RunEvent is produced per unique target dataset in the batch. Each RunEvent has:
 *   - exactly 1 output  (the target table) carrying a ColumnLineage facet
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

    /** Identifies this converter as the producer of the lineage events. */
    private static final URI PRODUCER =
            URI.create("https://github.com/lineage/collibra-openlineage");

    private static final String JOB_NAMESPACE = "collibra";
    private static final String JOB_NAME = "lineage-import";

    /** Factory for all OpenLineage model objects; thread-safe and stateless. */
    private final OpenLineage ol = new OpenLineage(PRODUCER);

    /**
     * Converts a batch of edges into one RunEvent per unique target dataset.
     */
    public List<OpenLineage.RunEvent> convert(List<CollibraEdge> edges) {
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
    private OpenLineage.RunEvent buildRunEvent(List<CollibraEdge> edges) {
        OpenLineage.Run run = ol.newRunBuilder()
                .runId(UUID.randomUUID())
                .build();

        OpenLineage.Job job = ol.newJobBuilder()
                .namespace(JOB_NAMESPACE)
                .name(JOB_NAME)
                .build();

        return ol.newRunEventBuilder()
                .eventType(OpenLineage.RunEvent.EventType.COMPLETE)
                .eventTime(ZonedDateTime.now())
                .run(run)
                .job(job)
                .inputs(buildInputs(edges))
                .outputs(List.of(buildOutput(edges)))
                .build();
    }

    /** One InputDataset per unique source dataset, carrying the columns referenced by this target. */
    private List<OpenLineage.InputDataset> buildInputs(List<CollibraEdge> edges) {
        Map<String, String[]> inputMeta = new LinkedHashMap<>();   // srcKey -> [namespace, name]
        Map<String, Set<String>> inputCols = new LinkedHashMap<>(); // srcKey -> referenced columns

        for (CollibraEdge edge : edges) {
            String srcKey = datasetKey(edge.src());
            inputMeta.computeIfAbsent(srcKey,
                    k -> new String[]{namespace(edge.src()), datasetName(edge.src())});
            inputCols.computeIfAbsent(srcKey, k -> new LinkedHashSet<>())
                     .add(edge.src().leaf().name());
        }

        return inputMeta.entrySet().stream()
                .map(e -> ol.newInputDatasetBuilder()
                        .namespace(e.getValue()[0])
                        .name(e.getValue()[1])
                        .facets(ol.newDatasetFacetsBuilder()
                                .schema(schemaFacet(inputCols.get(e.getKey())))
                                .build())
                        .build())
                .collect(Collectors.toList());
    }

    /** The single OutputDataset for this target, with schema + column-level lineage facets. */
    private OpenLineage.OutputDataset buildOutput(List<CollibraEdge> edges) {
        CollibraEndpoint trg = edges.get(0).trg();

        // output column -> ordered list of source input fields feeding it
        Map<String, List<OpenLineage.InputField>> fields = new LinkedHashMap<>();
        for (CollibraEdge edge : edges) {
            String outputColumn = edge.trg().leaf().name();
            OpenLineage.InputField inputField = ol.newInputFieldBuilder()
                    .namespace(namespace(edge.src()))
                    .name(datasetName(edge.src()))
                    .field(edge.src().leaf().name())
                    .build();
            fields.computeIfAbsent(outputColumn, k -> new ArrayList<>()).add(inputField);
        }

        OpenLineage.ColumnLineageDatasetFacetFieldsBuilder fieldsBuilder =
                ol.newColumnLineageDatasetFacetFieldsBuilder();
        fields.forEach((column, inputFields) ->
                fieldsBuilder.put(column, ol.newColumnLineageDatasetFacetFieldsAdditionalBuilder()
                        .inputFields(inputFields)
                        .build()));

        OpenLineage.ColumnLineageDatasetFacet columnLineage = ol.newColumnLineageDatasetFacetBuilder()
                .fields(fieldsBuilder.build())
                .build();

        OpenLineage.DatasetFacets facets = ol.newDatasetFacetsBuilder()
                .schema(schemaFacet(fields.keySet()))
                .columnLineage(columnLineage)
                .build();

        return ol.newOutputDatasetBuilder()
                .namespace(namespace(trg))
                .name(datasetName(trg))
                .facets(facets)
                .build();
    }

    private OpenLineage.SchemaDatasetFacet schemaFacet(Collection<String> columnNames) {
        List<OpenLineage.SchemaDatasetFacetFields> schemaFields = columnNames.stream()
                .map(name -> ol.newSchemaDatasetFacetFieldsBuilder().name(name).build())
                .collect(Collectors.toList());
        return ol.newSchemaDatasetFacetBuilder().fields(schemaFields).build();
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
