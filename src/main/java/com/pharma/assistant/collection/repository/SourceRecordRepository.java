package com.pharma.assistant.collection.repository;

import java.util.Arrays;
import java.util.List;

import com.pharma.assistant.collection.domain.SourceRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SourceRecordRepository {

	// 해시가 같으면 아무것도 바꾸지 않는다. 그래서 retrieved_at은 지금 내용을 처음 받은 시각이다.
	private static final String UPSERT = """
			insert into source_record
			    (source, external_id, payload, content_hash, source_updated_on, source_version, source_url, collection_run_id)
			values (?, ?, ?::jsonb, ?, ?, ?, ?, ?)
			on conflict (source, external_id) do update set
			    payload = excluded.payload,
			    content_hash = excluded.content_hash,
			    source_updated_on = excluded.source_updated_on,
			    source_version = excluded.source_version,
			    source_url = excluded.source_url,
			    collection_run_id = excluded.collection_run_id,
			    retrieved_at = now()
			where source_record.content_hash <> excluded.content_hash
			""";

	private final JdbcTemplate jdbc;

	SourceRecordRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** @return 새로 넣었거나 내용이 바뀐 행 수 */
	@Transactional
	public int upsert(long runId, List<SourceRecord> records) {
		List<Object[]> rows = records.stream()
			.map(record -> new Object[] { record.source(), record.externalId(), record.payload().json(),
					record.payload().sha256(), record.sourceUpdatedOn(), record.sourceVersion(), record.sourceUrl(),
					runId })
			.toList();
		return Arrays.stream(this.jdbc.batchUpdate(UPSERT, rows)).sum();
	}

}
