package com.pharma.assistant.common;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ErrorResponseTests.SampleController.class)
@Import(ErrorResponseTests.SampleController.class)
class ErrorResponseTests {

	private static final String UUID_PATTERN = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

	@Autowired
	MockMvc mvc;

	@Test
	void 예상하지_못한_오류는_내부_메시지를_숨기고_요청_ID를_알려준다() throws Exception {
		mvc.perform(get("/sample/failure").header(RequestIdFilter.HEADER, "req-1"))
			.andExpect(status().isInternalServerError())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(header().string(RequestIdFilter.HEADER, "req-1"))
			.andExpect(jsonPath("$.requestId").value("req-1"))
			.andExpect(content().string(not(containsString("secret-table"))));
	}

	@Test
	void 입력값이_틀리면_어느_필드인지_알려준다() throws Exception {
		mvc.perform(post("/sample/input").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.errors[0].field").value("name"))
			.andExpect(jsonPath("$.requestId").value(matchesPattern(UUID_PATTERN)));
	}

	@Test
	void 없는_주소는_404_ProblemDetail이다() throws Exception {
		mvc.perform(get("/sample/nothing"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.requestId").exists());
	}

	@Test
	void 형식에_맞지_않는_요청_ID는_버리고_새로_만든다() throws Exception {
		mvc.perform(get("/sample/ok").header(RequestIdFilter.HEADER, "bad id\nfake log"))
			.andExpect(status().isOk())
			.andExpect(header().string(RequestIdFilter.HEADER, matchesPattern(UUID_PATTERN)));
	}

	@RestController
	static class SampleController {

		@GetMapping("/sample/ok")
		String ok() {
			return "ok";
		}

		@GetMapping("/sample/failure")
		String failure() {
			throw new IllegalStateException("secret-table 조회 실패");
		}

		@PostMapping("/sample/input")
		String input(@Valid @RequestBody SampleInput input) {
			return input.name();
		}

	}

	record SampleInput(@NotBlank String name) {
	}

}
