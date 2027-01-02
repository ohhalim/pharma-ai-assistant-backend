package com.pharma.assistant.collection.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ClinicalTrialsClientTests {

	private final List<Duration> waits = new ArrayList<>();

	private final RestClient.Builder builder = RestClient.builder();

	private final MockRestServiceServer api = MockRestServiceServer.bindTo(this.builder).build();

	private final ClinicalTrialsClient client = new ClinicalTrialsClient(this.builder,
			new ClinicalTrialsProperties("https://ctgov.test/api/v2", "nsclc", "cancer", 2, Duration.ofSeconds(1),
					Duration.ofSeconds(1), 3, Duration.ofSeconds(1)),
			this.waits::add);

	@Test
	void Retry_After가_있으면_그만큼_기다렸다가_다시_부른다() {
		HttpHeaders headers = new HttpHeaders();
		headers.set(HttpHeaders.RETRY_AFTER, "7");
		this.api.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));
		this.api.expect(anything())
			.andRespond(withSuccess("{\"dataTimestamp\":\"2026-12-29T10:00:05\"}", MediaType.APPLICATION_JSON));

		assertThat(this.client.fetchDataTimestamp()).isEqualTo("2026-12-29T10:00:05");
		assertThat(this.waits).containsExactly(Duration.ofSeconds(7));
	}

	@Test
	void 서버_오류는_간격을_늘리며_정해진_횟수까지만_재시도한다() {
		this.api.expect(ExpectedCount.times(3), anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

		assertThatThrownBy(this.client::fetchDataTimestamp).isInstanceOf(HttpServerErrorException.class);
		assertThat(this.waits).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
		this.api.verify();
	}

	@Test
	void 잘못된_요청은_재시도하지_않는다() {
		this.api.expect(ExpectedCount.once(), anything()).andRespond(withStatus(HttpStatus.BAD_REQUEST));

		assertThatThrownBy(() -> this.client.fetchPage(null)).isInstanceOf(HttpClientErrorException.class);
		assertThat(this.waits).isEmpty();
	}

}
