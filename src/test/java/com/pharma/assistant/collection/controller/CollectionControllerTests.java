package com.pharma.assistant.collection.controller;

import java.util.List;

import com.pharma.assistant.collection.domain.CollectionRun;
import com.pharma.assistant.collection.service.TrialCollector;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CollectionControllerTests {

	private static final String PATH = "/api/admin/collections/clinicaltrials_gov/runs";

	@Nested
	@WebMvcTest(CollectionController.class)
	@ActiveProfiles("local")
	@Import(SyncExecutor.class)
	class Local {

		@Autowired
		MockMvc mvc;

		@MockitoBean
		TrialCollector collector;

		@Test
		void 수집을_시작하고_실행_번호를_돌려준다() throws Exception {
			given(this.collector.start()).willReturn(7L);

			this.mvc.perform(post(PATH)).andExpect(status().isAccepted()).andExpect(jsonPath("$.runId").value(7));

			verify(this.collector).collect(7L);
		}

		@Test
		void 수집_이력을_돌려준다() throws Exception {
			given(this.collector.recentRuns()).willReturn(List.of(new CollectionRun(7L, "clinicaltrials_gov", "nsclc",
					"FULL", "SUCCEEDED", "2026-12-29T10:00:05", 3, 1, null, null, null)));

			this.mvc.perform(get("/api/admin/collections/runs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(7))
				.andExpect(jsonPath("$[0].status").value("SUCCEEDED"));
		}

		@Test
		void 없는_출처는_404다() throws Exception {
			this.mvc.perform(post("/api/admin/collections/unknown/runs")).andExpect(status().isNotFound());
		}

	}

	@Nested
	@WebMvcTest(CollectionController.class)
	class NotLocal {

		@Autowired
		MockMvc mvc;

		@Test
		void local이_아니면_수집_API가_없다() throws Exception {
			this.mvc.perform(post(PATH)).andExpect(status().isNotFound());
		}

	}

	@TestConfiguration(proxyBeanMethods = false)
	static class SyncExecutor {

		@Bean
		TaskExecutor applicationTaskExecutor() {
			return new SyncTaskExecutor();
		}

	}

}
