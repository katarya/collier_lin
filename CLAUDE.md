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

Spring Boot 3.2 / Java 17+ / Maven. Collibra input models are Java records (no Lombok). Single-module project that converts Collibra column-level lineage files into OpenLineage `RunEvent` JSON consumable by Marquez UI.

OpenLineage events are built and serialized with the official client library
(`io.openlineage:openlineage-java`, version in the `openlineage.version` property), so the
output always matches the OpenLineage spec the client was generated from — including the correct
`producer` / `schemaURL` values that Marquez validates. There are no hand-rolled OpenLineage model
classes. Note: the OpenLineage `HttpTransport` needs Apache HttpClient 5.4+, so the pom raises the
Spring-Boot-managed `httpclient5.version` / `httpcore5.version` past their defaults.

### Package layout

```
com.lineage
├── controller/   LineageController      – REST endpoints
├── service/      LineageConverterService – conversion logic (builds OpenLineage.RunEvent objects)
│                 MarquezPublisherService – publishes via OpenLineageClient + HttpTransport
└── model/
    └── collibra/    CollibraEdge, CollibraEndpoint, CollibraNode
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
- Edges are grouped by target dataset; each unique target → one `RunEvent` (eventType `COMPLETE`) with a single `OutputDataset` carrying a `ColumnLineage` facet
- The source datasets feeding that target → the `RunEvent`'s `InputDataset` list

### Configuration

`application.yml` key properties:

| Property | Default | Purpose |
|----------|---------|---------|
| `marquez.base-url` | `http://localhost:5000` | Marquez server |
| `marquez.api-path` | `/api/v1/lineage` | OpenLineage ingest path |
| `server.port` | `8080` | App port |
