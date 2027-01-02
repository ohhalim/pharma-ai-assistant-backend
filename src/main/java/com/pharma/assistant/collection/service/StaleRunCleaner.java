package com.pharma.assistant.collection.service;

import com.pharma.assistant.collection.repository.CollectionRunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * 앱이 수집 도중 죽으면 RUNNING이 남아 다음 수집을 막는다. 요청을 받기 전에 정리한다. 서버가 한 대라는 전제다.
 */
@Component
class StaleRunCleaner implements SmartInitializingSingleton {

	private static final Logger log = LoggerFactory.getLogger(StaleRunCleaner.class);

	private final CollectionRunRepository runs;

	StaleRunCleaner(CollectionRunRepository runs) {
		this.runs = runs;
	}

	@Override
	public void afterSingletonsInstantiated() {
		int cleaned = this.runs.failAllRunning("앱이 종료되어 수집이 중단됐습니다");
		if (cleaned > 0) {
			log.warn("중단된 수집 {}건을 FAILED로 바꿨습니다", cleaned);
		}
	}

}
