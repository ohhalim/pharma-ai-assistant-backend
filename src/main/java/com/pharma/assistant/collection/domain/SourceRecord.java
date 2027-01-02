package com.pharma.assistant.collection.domain;

import java.time.LocalDate;

public record SourceRecord(String source, String externalId, CanonicalJson payload, LocalDate sourceUpdatedOn,
		String sourceVersion, String sourceUrl) {
}
