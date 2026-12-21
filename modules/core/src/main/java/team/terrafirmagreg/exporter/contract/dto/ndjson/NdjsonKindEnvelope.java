package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonProperty;

public record NdjsonKindEnvelope(@JsonProperty("$v") int version, String shape, String kind) {}
