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
     * Uses the real snippet/lineage_snippet.json to verify the full conversion.
     *
     * Expected from the snippet (2 edges):
     *   inputs:
     *     1. Denodo-Edge_System / dda_hospital.dda_hospital.rv_system_patient_state_hourly_w_encounter_summary_all
     *     2. ROCCLA002QL001_System / CLARITY.dbo.PATIENT
     *   outputs:
     *     1. Denodo-Edge_System / dda_hospital.dda_hospital.rv_system_state_hourly
     *        schema + columnLineage: transfer_region_geo_t1 ← (src above, transfer_region_geo_t1)
     *     2. Denodo-Edge_System / global.global.bv_clarity_dbo_patient
     *        schema + columnLineage: veteran_status_c ← (ROCCLA002QL001_System, CLARITY.dbo.PATIENT, VETERAN_STATUS_C)
     */
    @Test
    void convertCollibraSnippet() throws Exception {
        List<CollibraEdge> edges = objectMapper.readValue(
                new File("snippet/lineage_snippet.json"),
                new TypeReference<>() {});

        RunEvent event = converterService.convert(edges);

        assertThat(event.eventType()).isEqualTo("COMPLETE");
        assertThat(event.run().runId()).isNotBlank();
        assertThat(event.inputs()).hasSize(2);
        assertThat(event.outputs()).hasSize(2);

        // --- Output 1: rv_system_state_hourly ---
        OutputDataset out1 = event.outputs().stream()
                .filter(o -> o.name().contains("rv_system_state_hourly"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("rv_system_state_hourly output not found"));

        assertThat(out1.namespace()).isEqualTo("Denodo-Edge_System");
        assertThat(out1.facets()).containsKey("schema");
        assertThat(out1.facets()).containsKey("columnLineage");

        ColumnLineageDatasetFacet facet1 =
                (ColumnLineageDatasetFacet) out1.facets().get("columnLineage");
        assertThat(facet1.fields()).containsKey("transfer_region_geo_t1");

        InputField srcField1 = facet1.fields().get("transfer_region_geo_t1").inputFields().get(0);
        assertThat(srcField1.namespace()).isEqualTo("Denodo-Edge_System");
        assertThat(srcField1.name())
                .isEqualTo("dda_hospital.dda_hospital.rv_system_patient_state_hourly_w_encounter_summary_all");
        assertThat(srcField1.field()).isEqualTo("transfer_region_geo_t1");

        // --- Output 2: bv_clarity_dbo_patient ---
        OutputDataset out2 = event.outputs().stream()
                .filter(o -> o.name().contains("bv_clarity_dbo_patient"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("bv_clarity_dbo_patient output not found"));

        assertThat(out2.namespace()).isEqualTo("Denodo-Edge_System");
        assertThat(out2.facets()).containsKey("schema");

        ColumnLineageDatasetFacet facet2 =
                (ColumnLineageDatasetFacet) out2.facets().get("columnLineage");
        assertThat(facet2.fields()).containsKey("veteran_status_c");

        InputField srcField2 = facet2.fields().get("veteran_status_c").inputFields().get(0);
        assertThat(srcField2.namespace()).isEqualTo("ROCCLA002QL001_System");
        assertThat(srcField2.name()).isEqualTo("CLARITY.dbo.PATIENT");
        assertThat(srcField2.field()).isEqualTo("VETERAN_STATUS_C");
    }
}
