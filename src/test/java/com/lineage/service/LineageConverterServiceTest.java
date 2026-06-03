package com.lineage.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineage.model.collibra.CollibraEdge;
import com.lineage.model.openlineage.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class LineageConverterServiceTest {

    @Autowired
    private LineageConverterService converterService;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * Uses the real snippet/lineage_snippet.json (2 edges, 2 unique target datasets).
     *
     * Expected: 2 RunEvents, one per target dataset.
     *   RunEvent 1 — output: dda_hospital.dda_hospital.rv_system_state_hourly
     *                input:  dda_hospital.dda_hospital.rv_system_patient_state_hourly_w_encounter_summary_all
     *   RunEvent 2 — output: global.global.bv_clarity_dbo_patient
     *                input:  CLARITY.dbo.PATIENT
     */
    @Test
    void convertCollibraSnippet() throws Exception {
        List<CollibraEdge> edges = objectMapper.readValue(
                new File("snippet/lineage_snippet.json"),
                new TypeReference<>() {});

        List<RunEvent> events = converterService.convert(edges);

        assertThat(events).hasSize(2);
        events.forEach(e -> {
            assertThat(e.eventType()).isEqualTo("COMPLETE");
            assertThat(e.run().runId()).isNotBlank();
            assertThat(e.outputs()).hasSize(1);
            assertThat(e.inputs()).isNotEmpty();
        });

        // --- RunEvent for rv_system_state_hourly ---
        RunEvent event1 = events.stream()
                .filter(e -> e.outputs().get(0).name().contains("rv_system_state_hourly"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("rv_system_state_hourly event not found"));

        OutputDataset out1 = event1.outputs().get(0);
        assertThat(out1.namespace()).isEqualTo("Denodo-Edge_System");
        assertThat(out1.facets()).containsKeys("schema", "columnLineage");

        ColumnLineageDatasetFacet facet1 = (ColumnLineageDatasetFacet) out1.facets().get("columnLineage");
        assertThat(facet1.fields()).containsKey("transfer_region_geo_t1");

        InputField src1 = facet1.fields().get("transfer_region_geo_t1").inputFields().get(0);
        assertThat(src1.namespace()).isEqualTo("Denodo-Edge_System");
        assertThat(src1.name()).isEqualTo(
                "dda_hospital.dda_hospital.rv_system_patient_state_hourly_w_encounter_summary_all");
        assertThat(src1.field()).isEqualTo("transfer_region_geo_t1");

        // --- RunEvent for bv_clarity_dbo_patient ---
        RunEvent event2 = events.stream()
                .filter(e -> e.outputs().get(0).name().contains("bv_clarity_dbo_patient"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("bv_clarity_dbo_patient event not found"));

        OutputDataset out2 = event2.outputs().get(0);
        assertThat(out2.namespace()).isEqualTo("Denodo-Edge_System");

        ColumnLineageDatasetFacet facet2 = (ColumnLineageDatasetFacet) out2.facets().get("columnLineage");
        assertThat(facet2.fields()).containsKey("veteran_status_c");

        InputField src2 = facet2.fields().get("veteran_status_c").inputFields().get(0);
        assertThat(src2.namespace()).isEqualTo("ROCCLA002QL001_System");
        assertThat(src2.name()).isEqualTo("CLARITY.dbo.PATIENT");
        assertThat(src2.field()).isEqualTo("VETERAN_STATUS_C");
    }
}
