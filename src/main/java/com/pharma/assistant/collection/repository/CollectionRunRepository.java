package com.pharma.assistant.collection.repository;

import java.util.List;

import com.pharma.assistant.collection.domain.CollectionRun;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CollectionRunRepository {

	private final JdbcClient jdbc;

	CollectionRunRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** 같은 범위에 RUNNING이 이미 있으면 DuplicateKeyException이 난다. */
	public long start(String source, String scope, String mode) {
		return this.jdbc
			.sql("insert into collection_run (source, scope, mode, status) values (?, ?, ?, 'RUNNING') returning id")
			.params(source, scope, mode)
			.query(Long.class)
			.single();
	}

	public void succeed(long id, String sourceVersion, int fetched, int changed) {
		this.jdbc.sql("""
				update collection_run
				set status = 'SUCCEEDED', source_version = ?, fetched_count = ?, changed_count = ?, finished_at = now()
				where id = ? and status = 'RUNNING'
				""").params(sourceVersion, fetched, changed, id).update();
	}

	public void fail(long id, int fetched, int changed, String errorMessage) {
		this.jdbc.sql("""
				update collection_run
				set status = 'FAILED', fetched_count = ?, changed_count = ?, error_message = ?, finished_at = now()
				where id = ? and status = 'RUNNING'
				""").params(fetched, changed, errorMessage, id).update();
	}

	public int failAllRunning(String errorMessage) {
		return this.jdbc
			.sql("update collection_run set status = 'FAILED', error_message = ?, finished_at = now() where status = 'RUNNING'")
			.param(errorMessage)
			.update();
	}

	public List<CollectionRun> findRecent(int limit) {
		return this.jdbc.sql("""
				select id, source, scope, mode, status, source_version, fetched_count, changed_count,
				       error_message, started_at, finished_at
				from collection_run order by id desc limit ?
				""").param(limit).query(CollectionRun.class).list();
	}

}
