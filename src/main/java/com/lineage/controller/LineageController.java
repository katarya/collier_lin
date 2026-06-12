package com.lineage.controller;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineage.model.collibra.CollibraEdge;
import com.lineage.service.LineageConverterService;
import com.lineage.service.MarquezPublisherService;
import io.openlineage.client.OpenLineage;
import io.openlineage.client.OpenLineageClientUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * REST API for converting Collibra lineage files.
 *
 * Both endpoints stream-parse the input with Jackson's MappingIterator so only
 * {@code lineage.batch-size} edges are held in memory at a time.
 *
 * RunEvents are serialized with the OpenLineage client's own ObjectMapper
 * ({@link OpenLineageClientUtils#newObjectMapper()}) so the output JSON matches the
 * OpenLineage spec exactly (event time, producer URI, schemaURL, omitted nulls).
 *
 * POST /api/v1/lineage/convert  – returns a JSON array of RunEvents (one per target dataset)
 * POST /api/v1/lineage/publish  – publishes each RunEvent to Marquez, returns event count
 */
@RestController
@RequestMapping("/api/v1/lineage")
public class LineageController {

    @Value("${lineage.batch-size:500}")
    private int batchSize;

    private final LineageConverterService converterService;
    private final MarquezPublisherService publisherService;

    /** Parses the Collibra input (Spring-managed, configured for our records). */
    private final ObjectMapper collibraMapper;

    /** Serializes OpenLineage events per spec; independent of Spring's mapper config. */
    private final ObjectMapper openLineageMapper = OpenLineageClientUtils.newObjectMapper();

    public LineageController(LineageConverterService converterService,
                             MarquezPublisherService publisherService,
                             ObjectMapper collibraMapper) {
        this.converterService = converterService;
        this.publisherService = publisherService;
        this.collibraMapper = collibraMapper;
    }

    /**
     * Convert a Collibra lineage JSON file to a JSON array of OpenLineage RunEvents.
     * The response is streamed — RunEvents are written to the output as each batch completes.
     *
     * curl -F "file=@lineage.json" http://localhost:8080/api/v1/lineage/convert
     */
    @PostMapping(value = "/convert", consumes = "multipart/form-data")
    public ResponseEntity<StreamingResponseBody> convert(
            @RequestParam("file") MultipartFile file) throws IOException {

        // Capture stream before entering the lambda
        var inputStream = file.getInputStream();

        StreamingResponseBody body = outputStream -> {
            try (MappingIterator<CollibraEdge> it = collibraMapper.readerFor(CollibraEdge.class)
                         .readValues(inputStream);
                 JsonGenerator gen = openLineageMapper.createGenerator(outputStream)) {
                gen.writeStartArray();
                processBatches(it, event -> {
                    try {
                        openLineageMapper.writeValue(gen, event);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
                gen.writeEndArray();
            }
        };

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
    }

    /**
     * Convert a Collibra lineage JSON file and publish each RunEvent to Marquez.
     * Returns the number of RunEvents published.
     *
     * curl -F "file=@lineage.json" http://localhost:8080/api/v1/lineage/publish
     */
    @PostMapping(value = "/publish", consumes = "multipart/form-data")
    public ResponseEntity<String> publish(
            @RequestParam("file") MultipartFile file) throws IOException {

        int[] count = {0};
        try (MappingIterator<CollibraEdge> it = collibraMapper.readerFor(CollibraEdge.class)
                     .readValues(file.getInputStream())) {
            processBatches(it, event -> {
                publisherService.publish(event);
                count[0]++;
            });
        }
        return ResponseEntity.ok("Published " + count[0] + " RunEvent(s) to Marquez");
    }

    /**
     * Reads edges from the iterator in batches of {@code batchSize}.
     * Each batch is converted into one RunEvent per unique target dataset and passed to the handler.
     * Only one batch of edges is held in memory at a time.
     */
    private void processBatches(MappingIterator<CollibraEdge> it,
                                Consumer<OpenLineage.RunEvent> handler) {
        List<CollibraEdge> batch = new ArrayList<>(batchSize);
        while (it.hasNext()) {
            batch.add(it.next());
            if (batch.size() == batchSize) {
                converterService.convert(batch).forEach(handler);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            converterService.convert(batch).forEach(handler);
        }
    }
}
