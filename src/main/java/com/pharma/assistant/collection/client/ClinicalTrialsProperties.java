package com.pharma.assistant.collection.client;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param scope 수집 범위 이름. 같은 범위는 동시에 한 번만 수집한다
 * @param condition ClinicalTrials.gov 질병 검색어
 */
@ConfigurationProperties("collection.clinical-trials")
public record ClinicalTrialsProperties(String baseUrl, String scope, String condition, int pageSize,
		Duration connectTimeout, Duration readTimeout, int maxAttempts, Duration initialBackoff) {
}
