package com.pharma.assistant.collection.domain;

import java.time.OffsetDateTime;

public record CollectionRun(long id, String source, String scope, String mode, String status, String sourceVersion,
		int fetchedCount, int changedCount, String errorMessage, OffsetDateTime startedAt, OffsetDateTime finishedAt) {
}
