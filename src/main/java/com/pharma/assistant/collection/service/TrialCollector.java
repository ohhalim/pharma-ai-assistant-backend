package com.pharma.assistant.collection.service;

import java.time.LocalDate;
import java.util.List;

import com.pharma.assistant.collection.client.ClinicalTrialsClient;
import com.pharma.assistant.collection.client.ClinicalTrialsProperties;
import com.pharma.assistant.collection.domain.CanonicalJson;
import com.pharma.assistant.collection.domain.CollectionRun;
import com.pharma.assistant.collection.domain.SourceRecord;
import com.pharma.assistant.collection.repository.CollectionRunRepository;
import com.pharma.assistant.collection.repository.SourceRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/**
 * ClinicalTrials.gov 임상을 페이지 단위로 받아 원본 그대로 저장한다.
 * 외부 API를 부르는 동안에는 트랜잭션이 없고, 받은 한 페이지를 저장할 때만 짧게 연다.
 */
@Service
public class TrialCollector {

	public static final String SOURCE = "clinicaltrials_gov";

	private static final Logger log = LoggerFactory.getLogger(TrialCollector.class);

	private static final int MAX_ERROR_LENGTH = 1000;

	private static final int RECENT_RUNS = 20;

	private final ClinicalTrialsClient client;

	private final ClinicalTrialsProperties properties;

	private final CollectionRunRepository runs;

	private final SourceRecordRepository records;

	public TrialCollector(ClinicalTrialsClient client, ClinicalTrialsProperties properties, CollectionRunRepository runs,
			SourceRecordRepository records) {
		this.client = client;
		this.properties = properties;
		this.runs = runs;
		this.records = records;
	}

	/** 같은 범위가 이미 수집 중이면 DB의 부분 고유 인덱스가 막고, 409로 알린다. */
	public long start() {
		String scope = this.properties.scope();
		try {
			return this.runs.start(SOURCE, scope, "FULL");
		}
		catch (DuplicateKeyException ex) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 수집 중입니다: " + SOURCE + "/" + scope, ex);
		}
	}

	public List<CollectionRun> recentRuns() {
		return this.runs.findRecent(RECENT_RUNS);
	}

	public void collect(long runId) {
		int fetched = 0;
		int changed = 0;
		try {
			String version = this.client.fetchDataTimestamp();
			Integer totalCount = null;
			String pageToken = null;
			do {
				ClinicalTrialsClient.Page page = this.client.fetchPage(pageToken);
				List<SourceRecord> batch = page.studies().stream().map(study -> toRecord(study, version)).toList();
				changed += this.records.upsert(runId, batch);
				fetched += batch.size();
				totalCount = page.totalCount() != null ? page.totalCount() : totalCount;
				pageToken = page.nextPageToken();
				log.info("수집 {}: {}/{}건 받음, {}건 바뀜", runId, fetched, totalCount, changed);
			}
			while (pageToken != null);
			if (totalCount != null && totalCount != fetched) {
				log.warn("수집 {}: 받은 수 {}와 totalCount {}가 다릅니다", runId, fetched, totalCount);
			}
			this.runs.succeed(runId, version, fetched, changed);
		}
		catch (RuntimeException ex) {
			// 이미 저장한 페이지는 남긴다. 다시 돌리면 upsert가 같은 결과로 맞춘다.
			log.error("수집 {} 실패", runId, ex);
			String message = ex.getClass().getSimpleName() + ": " + ex.getMessage();
			this.runs.fail(runId, fetched, changed,
					message.substring(0, Math.min(message.length(), MAX_ERROR_LENGTH)));
		}
	}

	private static SourceRecord toRecord(JsonNode study, String version) {
		JsonNode protocol = study.path("protocolSection");
		String nctId = protocol.path("identificationModule").path("nctId").asString("");
		if (nctId.isEmpty()) {
			throw new IllegalStateException("nctId가 없는 임상이 있습니다");
		}
		String updatedOn = protocol.path("statusModule").path("lastUpdatePostDateStruct").path("date").asString("");
		return new SourceRecord(SOURCE, nctId, CanonicalJson.of(study),
				updatedOn.isEmpty() ? null : LocalDate.parse(updatedOn), version,
				"https://clinicaltrials.gov/study/" + nctId);
	}

}
