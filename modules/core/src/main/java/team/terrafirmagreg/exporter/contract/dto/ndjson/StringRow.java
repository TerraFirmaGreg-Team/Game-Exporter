package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonProperty;

public record StringRow(String id, @JsonProperty("v") String value) {}
