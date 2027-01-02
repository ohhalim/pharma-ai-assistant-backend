package com.pharma.assistant.collection.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import com.pharma.assistant.TestcontainersConfiguration;
import com.pharma.assistant.collection.client.ClinicalTrialsClient;
import com.pharma.assistant.collection.client.ClinicalTrialsProperties;
import com.pharma.assistant.collection.domain.CollectionRun;
import com.pharma.assistant.collection.repository.CollectionRunRepository;
import com.pharma.assistant.collection.repository.SourceRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 실제 API 응답을 저장한 파일(임상 3건, 2페이지)과 실제 PostgreSQL로 확인한다.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TrialCollectorTests {

	private static final String PAGE_2_TOKEN = "ZVQtvJSFx_E2wRk2CJf6_LLggIrMPd8od7KrgP4bnTqStA";

	private static final ClinicalTrialsProperties PROPERTIES = new ClinicalTrialsProperties("https://ctgov.test/api/v2",
			"nsclc", "non-small cell lung cancer", 2, Duration.ofSeconds(1), Duration.ofSeconds(1), 2, Duration.ZERO);

	@Autowired
	CollectionRunRepository runs;

	@Autowired
	SourceRecordRepository records;

	@Autowired
	StaleRunCleaner staleRunCleaner;

	@Autowired
	JdbcClient jdbc;

	MockRestServiceServer api;

	TrialCollector collector;

	@BeforeEach
	void setUp() {
		this.jdbc.sql("truncate source_record, collection_run").update();
		RestClient.Builder builder = RestClient.builder();
		this.api = MockRestServiceServer.bindTo(builder).build();
		this.collector = new TrialCollector(new ClinicalTrialsClient(builder, PROPERTIES, wait -> {
		}), PROPERTIES, this.runs, this.records);
	}

	@Test
	void 모든_페이지를_받아_원본을_저장한다() {
		respondWithAllPages();

		CollectionRun run = collect();

		assertThat(run.status()).isEqualTo("SUCCEEDED");
		assertThat(run.fetchedCount()).isEqualTo(3);
		assertThat(run.changedCount()).isEqualTo(3);
		assertThat(run.sourceVersion()).isEqualTo("2026-12-29T10:00:05");
		assertThat(this.jdbc.sql("""
				select payload #>> '{protocolSection,statusModule,whyStopped}' || '|' || source_updated_on || '|' || source_url
				from source_record where external_id = 'NCT02276560'
				""").query(String.class).single()).isEqualTo(
				"This study was terminated due to lack of funding.|2017-05-11|https://clinicaltrials.gov/study/NCT02276560");
		this.api.verify();
	}

	@Test
	void 두_번_수집해도_행_수가_같고_바뀐_것이_없다() {
		respondWithAllPages();
		collect();
		this.api.reset();
		respondWithAllPages();

		CollectionRun second = collect();

		assertThat(second.status()).isEqualTo("SUCCEEDED");
		assertThat(second.changedCount()).isZero();
		assertThat(recordCount()).isEqualTo(3);
	}

	@Test
	void 중간에_실패해도_다시_돌리면_전부_저장된다() {
		respondWithVersion();
		respondWithPage1(fixture("page-1.json"));
		this.api.expect(ExpectedCount.twice(), queryParam("pageToken", PAGE_2_TOKEN)).andRespond(withServerError());

		CollectionRun failed = collect();

		assertThat(failed.status()).isEqualTo("FAILED");
		assertThat(failed.fetchedCount()).isEqualTo(2);
		assertThat(failed.errorMessage()).contains("InternalServerError");
		assertThat(recordCount()).isEqualTo(2);

		this.api.reset();
		respondWithAllPages();

		CollectionRun retried = collect();

		assertThat(retried.status()).isEqualTo("SUCCEEDED");
		assertThat(retried.changedCount()).isEqualTo(1);
		assertThat(recordCount()).isEqualTo(3);
	}

	@Test
	void 내용이_바뀐_임상만_갱신되고_그래프_반영_대상이_된다() {
		respondWithAllPages();
		collect();
		this.jdbc.sql("update source_record set graph_synced_hash = content_hash").update();
		this.api.reset();
		respondWithVersion();
		respondWithPage1(fixture("page-1.json").replace("lack of funding", "low enrollment"));
		respondWithPage2();

		CollectionRun run = collect();

		assertThat(run.changedCount()).isEqualTo(1);
		List<String> unsynced = this.jdbc
			.sql("select external_id from source_record where graph_synced_hash is distinct from content_hash")
			.query(String.class)
			.list();
		assertThat(unsynced).containsExactly("NCT02276560");
	}

	@Test
	void 결과가_없으면_0건으로_성공한다() {
		respondWithVersion();
		respondWithPage1("{\"totalCount\":0,\"studies\":[]}");

		CollectionRun run = collect();

		assertThat(run.status()).isEqualTo("SUCCEEDED");
		assertThat(run.fetchedCount()).isZero();
	}

	@Test
	void 수집_중에_또_시작하면_409이고_앱이_다시_켜지면_풀린다() {
		this.collector.start();

		assertThatThrownBy(() -> this.collector.start()).isInstanceOf(ResponseStatusException.class)
			.hasMessageContaining("409");

		this.staleRunCleaner.afterSingletonsInstantiated();

		assertThat(this.runs.findRecent(1).getFirst().status()).isEqualTo("FAILED");
		this.collector.start();
	}

	private CollectionRun collect() {
		long runId = this.collector.start();
		this.collector.collect(runId);
		return this.runs.findRecent(1).getFirst();
	}

	private int recordCount() {
		return this.jdbc.sql("select count(*) from source_record").query(Integer.class).single();
	}

	private void respondWithAllPages() {
		respondWithVersion();
		respondWithPage1(fixture("page-1.json"));
		respondWithPage2();
	}

	private void respondWithVersion() {
		this.api.expect(requestTo("https://ctgov.test/api/v2/version"))
			.andRespond(withSuccess(fixture("version.json"), MediaType.APPLICATION_JSON));
	}

	private void respondWithPage1(String body) {
		this.api.expect(requestTo(containsString("/studies?")))
			.andExpect(queryParam("query.cond", "non-small%20cell%20lung%20cancer"))
			.andExpect(request -> assertThat(request.getURI().getQuery()).doesNotContain("pageToken"))
			.andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
	}

	private void respondWithPage2() {
		this.api.expect(queryParam("pageToken", PAGE_2_TOKEN))
			.andExpect(queryParam("query.cond", "non-small%20cell%20lung%20cancer"))
			.andRespond(withSuccess(fixture("page-2.json"), MediaType.APPLICATION_JSON));
	}

	private static String fixture(String name) {
		try {
			return new ClassPathResource("fixtures/clinicaltrials/" + name).getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
