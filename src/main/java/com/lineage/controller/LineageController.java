package com.lineage.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineage.model.collibra.CollibraEdge;
import com.lineage.model.openlineage.RunEvent;
import com.lineage.service.LineageConverterService;
import com.lineage.service.MarquezPublisherService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * REST API for converting Collibra lineage files.
 *
 * POST /api/v1/lineage/convert  – parse + convert, returns OpenLineage JSON
 * POST /api/v1/lineage/publish  – parse + convert + push to Marquez
 */
@RestController
@RequestMapping("/api/v1/lineage")
public class LineageController {

    private final LineageConverterService converterService;
    private final MarquezPublisherService publisherService;
    private final ObjectMapper objectMapper;

    public LineageController(LineageConverterService converterService,
                             MarquezPublisherService publisherService,
                             ObjectMapper objectMapper) {
        this.converterService = converterService;
        this.publisherService = publisherService;
        this.objectMapper = objectMapper;
    }

    /**
     * Convert a Collibra lineage JSON file to OpenLineage format and return it.
     *
     * curl -F "file=@lineage_snippet.json" http://localhost:8080/api/v1/lineage/convert
     */
    @PostMapping(value = "/convert", consumes = "multipart/form-data")
    public ResponseEntity<RunEvent> convert(@RequestParam("file") MultipartFile file)
            throws IOException {
        RunEvent event = converterService.convert(parseEdges(file));
        return ResponseEntity.ok(event);
    }

    /**
     * Convert a Collibra lineage JSON file and publish the RunEvent to Marquez.
     *
     * curl -F "file=@lineage_snippet.json" http://localhost:8080/api/v1/lineage/publish
     */
    @PostMapping(value = "/publish", consumes = "multipart/form-data")
    public ResponseEntity<String> publish(@RequestParam("file") MultipartFile file)
            throws IOException {
        RunEvent event = converterService.convert(parseEdges(file));
        publisherService.publish(event);
        return ResponseEntity.ok("Successfully published to Marquez");
    }

    private List<CollibraEdge> parseEdges(MultipartFile file) throws IOException {
        return objectMapper.readValue(file.getInputStream(), new TypeReference<>() {});
    }
}
