package com.pharma.assistant.collection.controller;

import java.util.List;

import com.pharma.assistant.collection.domain.CollectionRun;
import com.pharma.assistant.collection.service.TrialCollector;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 로그인이 생기기 전까지 local 프로필에서만 연다.
 */
@RestController
@Profile("local")
@RequestMapping("/api/admin/collections")
class CollectionController {

	private final TrialCollector trialCollector;

	private final TaskExecutor executor;

	CollectionController(TrialCollector trialCollector,
			@Qualifier("applicationTaskExecutor") TaskExecutor executor) {
		this.trialCollector = trialCollector;
		this.executor = executor;
	}

	@PostMapping("/{source}/runs")
	@ResponseStatus(HttpStatus.ACCEPTED)
	StartedRun start(@PathVariable String source) {
		if (!TrialCollector.SOURCE.equals(source)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "없는 출처입니다: " + source);
		}
		long runId = this.trialCollector.start();
		this.executor.execute(() -> this.trialCollector.collect(runId));
		return new StartedRun(runId);
	}

	@GetMapping("/runs")
	List<CollectionRun> runs() {
		return this.trialCollector.recentRuns();
	}

	record StartedRun(long runId) {
	}

}
