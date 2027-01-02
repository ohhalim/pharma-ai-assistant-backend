package com.pharma.assistant.collection.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * ClinicalTrials.gov API v2 호출. 한 번에 하나씩 부르고, 잠깐의 장애만 정해진 횟수까지 재시도한다.
 */
public class ClinicalTrialsClient {

	private static final Logger log = LoggerFactory.getLogger(ClinicalTrialsClient.class);

	// 결과표와 기관 목록까지 받으면 응답이 커서 필요한 필드만 요청한다.
	static final String FIELDS = String.join(",", "NCTId", "BriefTitle", "OverallStatus", "WhyStopped", "Phase",
			"StudyType", "StartDate", "CompletionDate", "LastUpdatePostDate", "LeadSponsorName", "LeadSponsorClass",
			"Condition", "ConditionMeshId", "ConditionMeshTerm", "InterventionType", "InterventionName",
			"InterventionOtherName", "ReferencePMID", "ReferenceType");

	private static final Duration MAX_WAIT = Duration.ofMinutes(1);

	private final RestClient http;

	private final ClinicalTrialsProperties properties;

	private final Sleeper sleeper;

	public ClinicalTrialsClient(RestClient.Builder builder, ClinicalTrialsProperties properties, Sleeper sleeper) {
		this.http = builder.baseUrl(properties.baseUrl()).build();
		this.properties = properties;
		this.sleeper = sleeper;
	}

	/** API가 알려 주는 데이터 기준 시각. */
	public String fetchDataTimestamp() {
		JsonNode body = withRetry(() -> this.http.get().uri("/version").retrieve().body(JsonNode.class));
		String timestamp = body == null ? "" : body.path("dataTimestamp").asString("");
		if (timestamp.isEmpty()) {
			throw new IllegalStateException("version 응답에 dataTimestamp가 없습니다");
		}
		return timestamp;
	}

	/** @param pageToken 첫 페이지는 null */
	public Page fetchPage(String pageToken) {
		JsonNode body = withRetry(() -> this.http.get().uri(uri -> {
			uri.path("/studies")
				.queryParam("query.cond", "{condition}")
				.queryParam("fields", FIELDS)
				.queryParam("pageSize", this.properties.pageSize())
				.queryParam("countTotal", true);
			if (pageToken == null) {
				return uri.build(this.properties.condition());
			}
			return uri.queryParam("pageToken", "{pageToken}").build(this.properties.condition(), pageToken);
		}).retrieve().body(JsonNode.class));
		if (body == null || !body.path("studies").isArray()) {
			throw new IllegalStateException("studies 응답에 studies 배열이 없습니다");
		}
		List<JsonNode> studies = new ArrayList<>();
		body.path("studies").forEach(studies::add);
		// totalCount는 첫 페이지에만, nextPageToken은 마지막 페이지를 뺀 나머지에만 있다.
		Integer totalCount = body.has("totalCount") ? body.path("totalCount").asInt() : null;
		String nextPageToken = body.has("nextPageToken") ? body.path("nextPageToken").asString() : null;
		return new Page(studies, totalCount, nextPageToken);
	}

	private <T> T withRetry(Supplier<T> call) {
		for (int attempt = 1;; attempt++) {
			try {
				return call.get();
			}
			catch (RestClientException ex) {
				Duration wait = waitBeforeRetry(ex, attempt);
				if (attempt >= this.properties.maxAttempts() || !isTemporary(ex) || wait.compareTo(MAX_WAIT) > 0) {
					throw ex;
				}
				log.warn("ClinicalTrials.gov 호출 실패 {}/{}, {}ms 뒤 재시도: {}", attempt, this.properties.maxAttempts(),
						wait.toMillis(), ex.getClass().getSimpleName());
				sleep(wait);
			}
		}
	}

	private static boolean isTemporary(RestClientException ex) {
		if (ex instanceof RestClientResponseException response) {
			return response.getStatusCode().is5xxServerError()
					|| response.getStatusCode().isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS);
		}
		return ex instanceof ResourceAccessException;
	}

	private Duration waitBeforeRetry(RestClientException ex, int attempt) {
		if (ex instanceof RestClientResponseException response && response.getResponseHeaders() != null) {
			String retryAfter = response.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER);
			if (retryAfter != null && retryAfter.matches("\\d{1,6}")) {
				return Duration.ofSeconds(Long.parseLong(retryAfter));
			}
		}
		return this.properties.initialBackoff().multipliedBy(1L << (attempt - 1));
	}

	private void sleep(Duration wait) {
		try {
			this.sleeper.sleep(wait);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("재시도를 기다리다 중단됐습니다", ex);
		}
	}

	public record Page(List<JsonNode> studies, Integer totalCount, String nextPageToken) {
	}

	@FunctionalInterface
	public interface Sleeper {

		void sleep(Duration duration) throws InterruptedException;

	}

}
