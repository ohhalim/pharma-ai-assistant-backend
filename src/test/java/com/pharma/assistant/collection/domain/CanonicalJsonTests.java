package com.pharma.assistant.collection.domain;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class CanonicalJsonTests {

	@Test
	void 키_순서만_다르면_해시가_같다() {
		JsonMapper mapper = new JsonMapper();
		CanonicalJson first = CanonicalJson.of(mapper.readTree("{\"a\":{\"x\":1,\"y\":[2,3]},\"b\":1}"));

		assertThat(CanonicalJson.of(mapper.readTree("{\"b\":1,\"a\":{\"y\":[2,3],\"x\":1}}"))).isEqualTo(first);
		assertThat(CanonicalJson.of(mapper.readTree("{\"b\":1,\"a\":{\"y\":[3,2],\"x\":1}}"))).isNotEqualTo(first);
	}

}
