# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

```bash
# Build
mvn clean package

# Run
mvn spring-boot:run

# Run all tests
mvn test

# Run a single test class
mvn test -Dtest=LineageConverterServiceTest

# Run a single test method
mvn test -Dtest=LineageConverterServiceTest#convertCollibraSnippet
```

Actuator endpoints at runtime: `GET /actuator/health`, `/actuator/info`, `/actuator/metrics`

## Architecture

Spring Boot 3.2 / Java 17+ / Maven. No Lombok — all model classes are Java records. Single-module project that converts Collibra column-level lineage files into OpenLineage `RunEvent` JSON consumable by Marquez UI.

### Package layout

```
com.lineage
├── controller/   LineageController      – REST endpoints
├── service/      LineageConverterService – conversion logic
│                 MarquezPublisherService – HTTP client to Marquez
├── model/
│   ├── collibra/    CollibraEdge, CollibraEndpoint, CollibraNode
│   └── openlineage/ RunEvent, Run, Job, InputDataset, OutputDataset,
│                    ColumnLineageDatasetFacet, ColumnLineageField, InputField,
│                    SchemaDatasetFacet, SchemaField
└── config/       AppConfig              – RestTemplate bean
```

### REST API

| Method | Path | Description |
|--------|------|-------------|
| POST | `/api/v1/lineage/convert` | Upload Collibra JSON file (`multipart/form-data`, param `file`), returns OpenLineage `RunEvent` JSON |
| POST | `/api/v1/lineage/publish` | Same as `/convert` but also POSTs the `RunEvent` to Marquez |

```bash
curl -F "file=@snippet/lineage_snippet.json" http://localhost:8080/api/v1/lineage/convert
```

### Collibra → OpenLineage mapping

Each Collibra file is an array of edges. Each edge has `src` and `trg`, each with:
- `nodes[]` – ordered `System → Database → Schema`
- `parent`  – the `Table`
- `leaf`    – the `Column`

Conversion rules:
- **OpenLineage namespace** = `System` node name (e.g. `Denodo-Edge_System`)
- **OpenLineage dataset name** = `Database.Schema.Table`
- Edges are grouped by target dataset; each unique target → one `OutputDataset` with a `ColumnLineage` facet
- Unique source datasets → `InputDataset` list
- The whole file maps to a single `RunEvent` (eventType `COMPLETE`)

### Configuration

`application.yml` key properties:

| Property | Default | Purpose |
|----------|---------|---------|
| `marquez.base-url` | `http://localhost:5000` | Marquez server |
| `marquez.api-path` | `/api/v1/lineage` | OpenLineage ingest path |
| `server.port` | `8080` | App port |
