package team.terrafirmagreg.exporter.contract.dto.ndjson;

import com.fasterxml.jackson.annotation.JsonProperty;

public record NdjsonEnvelope(@JsonProperty("$v") int version, String shape) {}
