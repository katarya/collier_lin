package com.lineage.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lineage.model.collibra.CollibraEdge;
import io.openlineage.client.OpenLineage;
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

        List<OpenLineage.RunEvent> events = converterService.convert(edges);

        assertThat(events).hasSize(2);
        events.forEach(e -> {
            assertThat(e.getEventType()).isEqualTo(OpenLineage.RunEvent.EventType.COMPLETE);
            assertThat(e.getRun().getRunId()).isNotNull();
            assertThat(e.getEventTime()).isNotNull();
            assertThat(e.getOutputs()).hasSize(1);
            assertThat(e.getInputs()).isNotEmpty();
        });

        // --- RunEvent for rv_system_state_hourly ---
        OpenLineage.RunEvent event1 = events.stream()
                .filter(e -> e.getOutputs().get(0).getName().contains("rv_system_state_hourly"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("rv_system_state_hourly event not found"));

        OpenLineage.OutputDataset out1 = event1.getOutputs().get(0);
        assertThat(out1.getNamespace()).isEqualTo("Denodo-Edge_System");
        assertThat(out1.getFacets().getSchema()).isNotNull();
        assertThat(out1.getFacets().getColumnLineage()).isNotNull();

        OpenLineage.ColumnLineageDatasetFacetFieldsAdditional col1 =
                out1.getFacets().getColumnLineage().getFields().getAdditionalProperties()
                        .get("transfer_region_geo_t1");
        assertThat(col1).isNotNull();

        OpenLineage.InputField src1 = col1.getInputFields().get(0);
        assertThat(src1.getNamespace()).isEqualTo("Denodo-Edge_System");
        assertThat(src1.getName()).isEqualTo(
                "dda_hospital.dda_hospital.rv_system_patient_state_hourly_w_encounter_summary_all");
        assertThat(src1.getField()).isEqualTo("transfer_region_geo_t1");

        // --- RunEvent for bv_clarity_dbo_patient ---
        OpenLineage.RunEvent event2 = events.stream()
                .filter(e -> e.getOutputs().get(0).getName().contains("bv_clarity_dbo_patient"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("bv_clarity_dbo_patient event not found"));

        OpenLineage.OutputDataset out2 = event2.getOutputs().get(0);
        assertThat(out2.getNamespace()).isEqualTo("Denodo-Edge_System");

        OpenLineage.ColumnLineageDatasetFacetFieldsAdditional col2 =
                out2.getFacets().getColumnLineage().getFields().getAdditionalProperties()
                        .get("veteran_status_c");
        assertThat(col2).isNotNull();

        OpenLineage.InputField src2 = col2.getInputFields().get(0);
        assertThat(src2.getNamespace()).isEqualTo("ROCCLA002QL001_System");
        assertThat(src2.getName()).isEqualTo("CLARITY.dbo.PATIENT");
        assertThat(src2.getField()).isEqualTo("VETERAN_STATUS_C");
    }
}
