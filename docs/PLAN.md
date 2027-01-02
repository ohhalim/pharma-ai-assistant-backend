# 백엔드 개발 계획

작성일 2026-12-29. 팀 회의(12/29)와 로드맵 문서를 기준으로 썼다.

문장 앞의 표시는 이렇게 읽는다.

- **[확정]** 팀 회의에서 정한 것. 바꾸려면 재현과 이야기한다.
- **[제안]** 아직 합의하지 않은 설계. 더 나은 근거가 있으면 바꿔도 된다.
- **[확인]** 구현 전에 실제 데이터나 문서로 확인해야 하는 것.

---

## 1. 무엇을 만드나

**[확정]** 두 부분으로 된 서비스다.

| 부분 | 하는 일 | 상태 |
| --- | --- | --- |
| 품질 조사 | 품질 담당자가 제조번호를 넣으면 시험·생산·조사 기록을 모아 원인 후보와 보고서 초안을 만든다. 사람이 확정한다. | 재현이 시스템 조회(MCP)와 검토·승인을 만들어 둠 |
| 암 지식그래프 | 한 질병의 임상, 약, 표적, 논문을 이어서 근거와 함께 보여준다. 히츠 하이퍼랩의 축소판이다. | **이 저장소에서 새로 만든다** |

화면은 왼쪽 메뉴(홈, 대시보드, 메시지)가 있는 업무 시스템 형태다. 채팅은 그 안의 기능 하나이고, 대화는 저장했다가 다시 열 수 있어야 한다.

### MVP 범위

**[확정]** 지식그래프 → 채팅 기록 관리 → 로그인·역할 구분. 셋이 끝나면 재현에게 알리고 연동 테스트를 한다.

### MVP 이후 (지금 만들지 않는다)

문헌·근거 검색(GMP 기준서, 이후 회수 기록·행정처분), 대화형 요청(조사 요청, 후속 질문), 실행 기록 확인, 접근 기록(감사 로그), 보고서 보관·다운로드(PDF), 파일 분석(CSV부터), 사내 설치(Docker, 이후 k3s).

---

## 2. 전체 구조

```
ClinicalTrials.gov ─┐
PubMed ─────────────┼─> 수집 작업 ─> PostgreSQL(원본) ─> 그래프 반영 ─┐
Open Targets 파일 ──┘        └──────────────────────────────────────┴─> Neo4j(관계)

화면 ─> Spring API ─┬─> PostgreSQL : 사용자, 대화, 메시지, 답변에 쓴 출처
                    ├─> Neo4j      : 근거 조회
                    └─> AI 서버(재현) : 질문 + 근거 → 답변
```

**[제안] 저장소별 책임**

- PostgreSQL: 원본 기록, 수집 이력, 사용자, 대화. 여기가 기준이다.
- Neo4j: 원본에서 만들어 낸 관계. 통째로 지워도 원본과 파일로 다시 만들 수 있어야 한다.

두 DB는 트랜잭션 하나로 묶을 수 없다. 그래서 원본을 먼저 저장하고, 아직 그래프에 반영되지 않은 행만 골라 반영한다. 반영이 실패하면 다음 실행 때 다시 집힌다. (4.4 참고)

### 기술 선택

| 선택 | 이유 | 버린 것 |
| --- | --- | --- |
| Spring Boot 4.2.1, Java 21 | 현재 안정 버전. 이 조합으로 빌드와 테스트 1회를 통과시켜 봤다 | FastAPI: 로드맵 1단계 문구에는 있으나 백엔드 저장소는 하림이 전담한다 |
| Neo4j 5.26 LTS Community | 장기 지원 버전이라 5월까지 올릴 일이 없다 | 2026.11: 새 버전이 매달 나온다 |
| Neo4j 드라이버 + Cypher | 대량 upsert와 관계 속성이 중심이라 쿼리를 직접 쓰는 편이 단순하다. JPA와 트랜잭션 관리자가 겹치지 않는다 | Spring Data Neo4j |
| DuckDB JDBC | Open Targets 파일이 Parquet뿐이라 Java에서 SQL로 읽는다 | Spark: 데이터 크기에 비해 과하다 |
| `collection_run` 테이블로 작업 관리 | 순차 수집 작업 3개라 충분하다 | Spring Batch: 작업이 늘면 다시 검토한다 |

Neo4j Community에서는 고유성 제약만 쓸 수 있다. 필수 속성 제약은 Enterprise 기능이므로 코드와 테스트로 막는다.

---

## 3. 0단계: 뼈대

저장소는 비어 있다. 아래로 시작한다.

```bash
curl "https://start.spring.io/starter.tgz?type=gradle-project&language=java&bootVersion=4.2.1&javaVersion=21&groupId=com.pharma&artifactId=pharma-ai-assistant-backend&name=pharma-ai-assistant&packageName=com.pharma.assistant&dependencies=web,validation,data-jpa,postgresql,flyway,neo4j,actuator,testcontainers" | tar xzf -
```

Spring Security는 3단계에서 넣는다. 먼저 넣으면 모든 API가 막힌다.

**할 일**

- `TestcontainersConfiguration`의 이미지 태그 `latest`를 `postgres:18`, `neo4j:5.26.35`로 고정
- `compose.yaml`: PostgreSQL, Neo4j. 데이터 볼륨과 상태 확인(healthcheck) 포함. PostgreSQL은 컴퓨터에 이미 설치된 것과 겹치지 않게 5433 포트로 연다
- `.env.example`, `.gitignore`(`.env`, `data/`)
- 공통 오류 응답(`ProblemDetail`), 요청 ID를 로그에 남기기
- GitHub Actions: PR마다 브랜치 이름 확인과 `./gradlew test`. 자동 배포(CD)는 배포할 서버가 정해진 뒤 만든다
- `main`에 첫 커밋 후 `dev` 브랜치 생성

**패키지 구조** (2026-12-31 하림 결정: 기능별 폴더 + 레이어드)

```
com.pharma.assistant
├── collection   외부 수집, 원본 저장, 실행 이력
├── graph        그래프 스키마, 반영, 조회 API, 근거 검색
├── chat         대화, 메시지, 답변 출처
├── ai           AI 서버 호출 (interface + stub + http)
├── user         사용자, 역할, 로그인
└── common       오류, 설정, 시간
```

기능 폴더 안은 층으로 나눈다. 필요한 층만 만든다.

| 폴더 | 하는 일 |
| --- | --- |
| `controller` | HTTP 요청을 받고 응답을 돌려준다 |
| `service` | 업무 흐름과 규칙 |
| `repository` | 우리 DB(PostgreSQL, Neo4j)에 읽고 쓴다 |
| `client` | 외부 API를 부른다 |
| `domain` | 위 층들이 주고받는 데이터 |

- 부르는 방향은 `controller → service → repository, client` 하나뿐이다. 층을 건너뛰거나 거꾸로 부르지 않는다.
- `repository`는 HTTP 상태 코드를 모른다. DB 오류를 409 같은 응답으로 바꾸는 일은 `service`가 한다.
- 인터페이스는 구현이 둘 이상일 때만 만든다. 지금은 AI 서버 호출(stub, 실제) 하나다.

**완료 기준**: 새로 clone해서 `docker compose up -d`와 `./gradlew bootRun`만으로 `/actuator/health`가 UP이고, CI가 통과한다.

---

## 4. 1단계: 지식그래프

### 4.1 범위

**[제안]** 비소세포폐암 하나(`MONDO_0005233`)와 그 하위 질병. 한 질병에서 정확도를 확인한 다음 넓힌다. 질병 ID와 검색어는 설정값으로 두어 코드 수정 없이 바꿀 수 있게 한다.

### 4.2 데이터 출처

| 순서 | 출처 | 가져오는 것 | 방식 |
| --- | --- | --- | --- |
| 1 | ClinicalTrials.gov API v2 | 임상 상태, 중단 이유, 단계, 의뢰기관, 연결된 논문 번호 | REST, 증분 |
| 2 | Open Targets 26.12 | 질병·약·표적의 표준 ID, 임상과 약의 연결, 작용 기전, 표적과 질병의 연관 점수 | Parquet 파일, 출시 때마다 교체 |
| 3 | PubMed E-utilities | 연결된 논문의 제목, 저널, 연도 | REST, 논문 번호로 조회 |

#### ClinicalTrials.gov

- 목록: `GET https://clinicaltrials.gov/api/v2/studies`, 인증 키 없음
- 전체: `query.cond=non-small cell lung cancer`, `countTotal=true`, `pageSize`(최대 1000)
- 다음 페이지: 응답의 `nextPageToken`을 `pageToken`에 넣고 나머지 조건은 그대로 보낸다. 마지막 페이지에는 토큰이 없다.
- 증분: `filter.advanced=AREA[LastUpdatePostDate]RANGE[2026-12-01,MAX]` (대괄호는 URL 인코딩)
- 데이터 기준 시각: `GET /api/v2/version`의 `dataTimestamp`
- 상세 페이지 주소: `https://clinicaltrials.gov/study/{nctId}`

주의할 점

- 결과표와 기관 목록까지 받으면 응답이 크다. `fields`로 필요한 것만 받는다. 후보: `NCTId, BriefTitle, OverallStatus, WhyStopped, Phase, StudyType, StartDate, CompletionDate, LastUpdatePostDate, LeadSponsorName, LeadSponsorClass, Condition, ConditionMeshId, ConditionMeshTerm, InterventionType, InterventionName, InterventionOtherName, ReferencePMID, ReferenceType`. 2026-12-31에 실제로 불러 확인했고 응답은 `src/test/resources/fixtures/clinicaltrials/`에 저장했다.
  - 임상 번호 `protocolSection.identificationModule.nctId`, 상태와 중단 이유 `protocolSection.statusModule`, 약 `protocolSection.armsInterventionsModule.interventions`, 논문 `protocolSection.referencesModule.references`
  - `totalCount`는 첫 페이지에만 있다. 값이 없는 항목은 키 자체가 빠지기도 한다
  - 1,000건 표본에서 시작일은 324건이 `2015-01`처럼 월까지만 있고 9건은 없다. 갱신일은 모두 일까지 있다
  - 약 이름 한 칸에 `Neoadjuvant Cisplatin, nab-paclitaxel`처럼 약이 여러 개 들어 있기도 하다. 이름만으로 잇지 않는다
- `fields`로 고른 항목만 저장하므로 `derivedSection.miscInfoModule`처럼 내용과 무관하게 바뀌는 값은 해시에 섞이지 않는다. 전체 레코드를 저장하게 되면 다시 확인한다.
- 공식 호출 한도를 찾지 못했다. 한 번에 하나씩 부르고, 429와 5xx는 간격을 늘려 재시도한다. `Retry-After`가 있으면 따른다.

#### Open Targets

- 출시 버전 26.12 고정. 데이터 폴더: `https://ftp.ebi.ac.uk/pub/databases/opentargets/platform/26.12/output/<데이터셋>`
- 받는 방법: `rsync -rpltvz --delete rsync.ebi.ac.uk::pub/databases/opentargets/platform/26.12/output/disease data/opentargets/26.12/`
- 파일은 `data/` 아래에 두고 커밋하지 않는다.

| 데이터셋 | 쓰는 곳 | 이름 확인 |
| --- | --- | --- |
| `disease` | 질병 노드, 하위 질병 | 공식 문서 |
| `target` | 표적 노드 | 26.12 변경 기록 |
| `drug_molecule` | 약 노드, 다른 이름 | 공식 저장소 이슈 |
| `drug_mechanism_of_action` | 약 → 표적 | 26.12 변경 기록 |
| `clinical_report` | 임상 → 약, 임상 → 질병 | 공식 문서 |
| `association_overall_direct` | 표적 → 질병 점수 | 폴더가 있는 것만 확인. 열은 미확인 |

2026-12-31에 위 5개 파일의 열을 확인했다. 결과와 주의할 점은 `docs/notes/open-targets-schema.md`에 있다. `association_overall_direct`는 아직 남았다.

**[확인]** 열 이름은 파일을 열어 `DESCRIBE SELECT * FROM read_parquet('.../*.parquet')`로 확인하고 결과를 `docs/notes/open-targets-schema.md`에 남긴다. 공식 API 코드에서 본 이름은 다음과 같다. 파일과 같다는 보장은 없다.

- `clinical_report`: `id, source, clinicalStage, title, trialOverallStatus, trialWhyStopped, trialStartDate, trialLiterature[{id, type}], trialStopReasonCategories, drugs[{drugFromSource, drugId}], diseases[{diseaseFromSource, diseaseId}], qualityControls, url, origin, provider`
- `clinical_target`: `id, drugId, targetId, diseases, maxClinicalStage, clinicalReportIds`

주의할 점

- `clinical_report`가 임상 번호와 표준 약 ID를 이미 이어 준다. 약 이름 매칭을 처음부터 직접 만들지 않는다.
- 임상 상태와 중단 이유는 Open Targets에도 있지만 3개월마다 바뀐다. **상태는 ClinicalTrials.gov 값을 쓰고, Open Targets는 표준 ID 연결에만 쓴다.**
- 같은 약이 염 형태별로 다른 ChEMBL ID를 가질 수 있다. 상위 분자(parent)로 모을지 결정하고 기록한다. **[확인]**
- 작용 기전에는 `curation` 값(`manual`, `electronic`)이 있다. 관계에 그대로 저장한다. 자동 추론된 기전을 사람이 정리한 것처럼 보여주면 안 된다.
- 예전 GraphQL 주소(`/api/v4/graphql`)는 26.09 데이터만 준다. API가 필요하면 `https://api.platform.opentargets.org/graphql`을 쓴다.

#### PubMed

- `https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esummary.fcgi?db=pubmed&retmode=json&id=...`
- 키 없이 초당 3회, 키가 있으면 초당 10회. 논문 번호를 묶어서 부른다.
- ClinicalTrials.gov의 참고문헌 종류가 `RESULT`, `DERIVED`인 것만 받는다. `BACKGROUND`는 임상 결과를 보고한 논문이 아니다.
- 초록은 저장하거나 화면에 통째로 싣지 않는다. 제목, 서지 정보, 링크만 쓴다.

### 4.3 원본 저장 (PostgreSQL)

`V1__collection.sql`. PostgreSQL 18에서 실행해 확인했다.

```sql
create table collection_run (
    id             bigint generated always as identity primary key,
    source         varchar(40)  not null,
    scope          varchar(100) not null,
    mode           varchar(20)  not null check (mode in ('FULL', 'INCREMENTAL')),
    status         varchar(20)  not null check (status in ('RUNNING', 'SUCCEEDED', 'FAILED')),
    source_version varchar(60),
    updated_from   date,
    fetched_count  int          not null default 0,
    changed_count  int          not null default 0,
    error_message  text,
    started_at     timestamptz  not null default now(),
    finished_at    timestamptz
);
create unique index ux_collection_run_running
    on collection_run (source, scope) where status = 'RUNNING';

create table source_record (
    id                bigint generated always as identity primary key,
    source            varchar(40)  not null,
    external_id       varchar(100) not null,
    payload           jsonb        not null,
    content_hash      char(64)     not null,
    graph_synced_hash char(64),
    source_updated_on date,
    source_version    varchar(60),
    source_url        text         not null,
    first_seen_at     timestamptz  not null default now(),
    retrieved_at      timestamptz  not null default now(),
    collection_run_id bigint       not null references collection_run (id),
    unique (source, external_id)
);
create index ix_source_record_unsynced
    on source_record (source, id) where graph_synced_hash is distinct from content_hash;
```

- 같은 수집 작업이 동시에 두 번 도는 것은 `ux_collection_run_running`이 막는다.
- 앱이 죽어 `RUNNING`으로 남은 행은 시작할 때 `FAILED`로 바꾼다. 서버가 한 대라는 전제다.
- `content_hash`는 키를 정렬한 JSON의 SHA-256이다. 해시가 같으면 행을 전혀 바꾸지 않는다. 그래서 `retrieved_at`은 지금 내용을 처음 받은 시각이다.
- ClinicalTrials.gov와 PubMed만 이 테이블에 넣는다. Open Targets는 버전별 파일 자체가 원본이다.

**증분 수집 규칙**

1. 시작일은 마지막으로 성공한 실행의 데이터 기준일에서 하루를 뺀 날짜다. 갱신일이 날짜 단위라 경계에서 빠지는 것을 막는다.
2. 겹쳐 받은 것은 upsert가 걸러 낸다.
3. 모든 페이지를 받은 뒤에만 `SUCCEEDED`로 바꾼다. 중간에 실패하면 다음 실행이 같은 시작일부터 다시 받는다.

### 4.4 그래프 모델 (Neo4j)

**[제안] 재현과 함께 검토하기로 한 부분이다.** 검토 전까지는 4.3의 원본 수집을 먼저 만든다. 원본 저장은 그래프 모델이 바뀌어도 그대로 쓴다.

```
(Publication)-[:REPORTS]->(Trial)-[:TESTS]->(Drug)-[:ACTS_ON]->(Target)
                          (Trial)-[:STUDIES]->(Disease)<-[:ASSOCIATED_WITH]-(Target)
```

| 노드 | 고유 키 | 주요 속성 |
| --- | --- | --- |
| Trial | `nctId` | name(제목), overallStatus, whyStopped, phases, sponsor, startDate, lastUpdatedOn |
| Drug | `chemblId` | name, aliases, drugType, maximumClinicalStage |
| Disease | `diseaseId` | name, aliases |
| Target | `ensemblId` | symbol, name |
| Publication | `pmid` | name(제목), journal, year |

| 관계 | 추가 속성 |
| --- | --- |
| TESTS | mappedBy(`OPEN_TARGETS`, `NAME`), nameFromSource |
| STUDIES | mappedBy, nameFromSource |
| ACTS_ON | actionType, mechanism, curation |
| ASSOCIATED_WITH | score |
| REPORTS | referenceType(`RESULT`, `DERIVED`) |

모든 관계에 `source`, `sourceVersion`, `sourceUrl`, `retrievedAt`, `syncId`를 넣는다.

```cypher
CREATE CONSTRAINT trial_nct_id IF NOT EXISTS FOR (n:Trial) REQUIRE n.nctId IS UNIQUE;
CREATE CONSTRAINT drug_chembl_id IF NOT EXISTS FOR (n:Drug) REQUIRE n.chemblId IS UNIQUE;
CREATE CONSTRAINT disease_id IF NOT EXISTS FOR (n:Disease) REQUIRE n.diseaseId IS UNIQUE;
CREATE CONSTRAINT target_ensembl_id IF NOT EXISTS FOR (n:Target) REQUIRE n.ensemblId IS UNIQUE;
CREATE CONSTRAINT publication_pmid IF NOT EXISTS FOR (n:Publication) REQUIRE n.pmid IS UNIQUE;
CREATE FULLTEXT INDEX entity_name IF NOT EXISTS
FOR (n:Drug|Disease|Target|Trial) ON EACH [n.name, n.symbol, n.aliases]
OPTIONS {indexConfig: {`fulltext.analyzer`: 'cjk'}};
```

**표준 ID가 없는 이름**: 노드를 만들지 않는다. 이름은 Trial 속성(`unmappedDrugs`, `unmappedConditions`)에 남기고 연결 비율을 수치로 보고한다. 이름만 비슷하다고 이으면 틀린 근거가 된다.

**Open Targets 출시 이후 등록된 임상**: 약 이름이 `drug_molecule`의 이름이나 다른 이름과 정확히 같을 때만 잇고 `mappedBy='NAME'`으로 표시한다.

**ASSOCIATED_WITH 범위 [제안]**: 이 질병의 연관 표적은 1만 개가 넘는다. 점수 상위 500개와, 그래프에 있는 약이 작용하는 표적만 넣는다.

#### 그래프 반영 방법

1. `source_record`에서 `graph_synced_hash`와 `content_hash`가 다른 행을 500건씩 읽는다.
2. Neo4j에 한 트랜잭션으로 반영한다.
3. 성공하면 `graph_synced_hash`에 **읽었던 해시**를 쓴다. 반영하는 사이 원본이 바뀌었으면 여전히 다르므로 다음에 다시 집힌다.

원본에서 사라진 관계도 지워야 한다. 이번 반영에서 건드리지 않은 관계를 `syncId`로 찾아 지운다. 아래 쿼리는 Neo4j 5.26.35에서 재실행, 약 1개 제거, 약 전부 제거를 확인했다.

```cypher
UNWIND $rows AS row
MERGE (t:Trial {nctId: row.nctId})
SET t += row.props
WITH t, row
CALL (t, row) {
  UNWIND row.drugs AS d
  MATCH (drug:Drug {chemblId: d.chemblId})
  MERGE (t)-[r:TESTS]->(drug)
  SET r += d.rel, r.syncId = $syncId
}
CALL (t) {
  MATCH (t)-[old:TESTS]->(:Drug)
  WHERE old.syncId <> $syncId
  DELETE old
}
```

`MATCH (drug)`에서 없는 약은 조용히 빠진다. 약 노드를 먼저 넣고, 요청한 관계 수와 만들어진 관계 수를 비교해 차이를 로그로 남긴다.

Open Targets 새 버전을 넣으면 임상이 바뀌지 않아도 연결이 달라진다. 버전을 바꿀 때는 `graph_synced_hash`를 비워 전체를 다시 반영한다.

### 4.5 조회 API

| 메서드 | 경로 | 하는 일 |
| --- | --- | --- |
| GET | `/api/graph/search?q=&types=&limit=` | 이름으로 노드 찾기 |
| GET | `/api/graph/nodes/{type}/{id}` | 노드 상세와 출처 |
| GET | `/api/graph/nodes/{type}/{id}/neighbors?relations=&limit=` | 한 단계 이웃. 화면의 그래프 그림용 |
| GET | `/api/graph/trials?diseaseId=&drugId=&targetId=&status=&cursor=` | 조건에 맞는 임상 목록 |
| POST | `/api/evidence/search` | 질문을 받아 근거 묶음 반환 (채팅에서 사용) |
| POST | `/api/admin/collections/{source}/runs` | 수집 실행 |
| GET | `/api/admin/collections/runs` | 수집 이력 |

수집 실행 API는 로그인(3단계) 전까지 `local` 프로필에서만 연다.

이웃 조회 응답

```json
{
  "nodes": [
    {"type": "Drug", "id": "CHEMBL0000001", "name": "가상약", "properties": {}}
  ],
  "edges": [
    {
      "type": "TESTS",
      "from": {"type": "Trial", "id": "NCT00000000"},
      "to": {"type": "Drug", "id": "CHEMBL0000001"},
      "properties": {"mappedBy": "OPEN_TARGETS"},
      "source": {
        "name": "open_targets",
        "version": "26.12",
        "url": "https://clinicaltrials.gov/study/NCT00000000",
        "retrievedAt": "2027-01-05T03:00:00Z"
      }
    }
  ],
  "truncated": false
}
```

이웃이 많은 노드가 있으므로 `limit` 상한을 두고, 잘렸으면 `truncated: true`로 알린다.

### 4.6 질문에서 근거 찾기

**[제안]** 질문 의도를 분류하지 않는다. 질문에 나온 이름을 찾고, 그 노드 주변의 근거를 정해진 순서로 모은다.

1. 질문에서 약·질병·표적 이름을 찾는다. `NCT` 번호가 있으면 바로 쓴다.
2. 찾은 노드와 이어진 임상, 약, 표적, 논문을 종류별 한도 안에서 모은다.
3. 근거마다 `E1`, `E2` 같은 번호와 출처를 붙인다.
4. 하나도 없으면 빈 목록을 돌려준다. 오류가 아니다.

**한국어 이름 문제**: 데이터는 영어인데 질문은 한국어다.

- 질병과 주요 약의 한국어 이름을 `aliases`에 넣는 사전 파일(`src/main/resources/aliases-ko.csv`)을 둔다. 열은 `type,id,alias,출처`다.
- Neo4j 기본 분석기는 "비소세포폐암에서"처럼 조사가 붙으면 "비소세포폐암"을 찾지 못한다. `cjk` 분석기나 "질문에 별칭이 포함되는지" 비교로는 찾았다.
- `cjk`는 두 글자 단위라 엉뚱한 이름도 걸린다. **포함 비교를 먼저 하고, 없을 때만 전문 검색을 쓴다.** 한두 글자 별칭과 짧은 유전자 기호는 단어 경계를 확인한다.
- 전문 검색에 사용자 입력을 그대로 넣으면 `/`, `(` 같은 문자에서 오류가 난다. 특수문자를 이스케이프한다.

### 4.7 완료 기준

- [ ] 같은 범위를 두 번 수집해도 `source_record` 수, 노드 수, 관계 수가 같다
- [ ] 수집 도중과 그래프 반영 도중에 각각 강제 종료하고 다시 돌려도 최종 수가 같다
- [ ] 첫 전체 수집에서 `source_record` 수가 API의 `totalCount`와 맞는다. 다르면 이유를 적는다
- [ ] 출처 속성이 빠진 관계가 0건이다
- [ ] 임상 중 약과 연결된 비율을 숫자로 보고한다
- [ ] 임상 20건을 뽑아 원본 페이지와 상태, 중단 이유, 약, 질병을 사람이 비교하고 결과를 기록한다
- [ ] 아래 질문 5개가 API로 답이 나오고, 답마다 출처 링크가 있다
- [ ] 존재하지 않는 이름을 물으면 빈 결과가 나온다

질문 5개

1. 비소세포폐암 임상 중 중단된 것과 그 이유는?
2. 이 약이 들어간 임상과 각각의 상태는?
3. 이 표적에 작용하는 약과, 그 약의 중단된 임상은?
4. 이 임상의 결과를 보고한 논문은?
5. 이 표적과 비소세포폐암을 잇는 약과 임상은?

출처 누락 확인 쿼리

```cypher
MATCH ()-[r]->()
WHERE r.source IS NULL OR r.sourceVersion IS NULL OR r.sourceUrl IS NULL OR r.retrievedAt IS NULL
RETURN type(r), count(*)
```

---

## 5. 2단계: 채팅 기록 관리

### 5.1 스키마

`V2__chat.sql`. PostgreSQL 18에서 실행해 확인했다.

```sql
create table app_user (
    id            bigint generated always as identity primary key,
    login_id      varchar(50)  not null unique,
    password_hash varchar(100) not null,
    display_name  varchar(50)  not null,
    role          varchar(20)  not null check (role in ('INVESTIGATOR', 'APPROVER', 'ADMIN')),
    enabled       boolean      not null default true,
    created_at    timestamptz  not null default now()
);

create table conversation (
    id              uuid primary key,
    user_id         bigint       not null references app_user (id),
    title           varchar(200) not null,
    created_at      timestamptz  not null default now(),
    last_message_at timestamptz  not null default now(),
    deleted_at      timestamptz
);
create index ix_conversation_list
    on conversation (user_id, last_message_at desc, id desc) where deleted_at is null;

create table message (
    id                uuid primary key,
    conversation_id   uuid        not null references conversation (id),
    seq               int         not null,
    role              varchar(20) not null check (role in ('USER', 'ASSISTANT')),
    status            varchar(20) not null check (status in ('PENDING', 'COMPLETED', 'NO_EVIDENCE', 'FAILED')),
    content           text        not null default '',
    client_message_id uuid,
    reply_to_id       uuid references message (id),
    model_version     varchar(100),
    latency_ms        int,
    error_code        varchar(50),
    created_at        timestamptz not null default now(),
    completed_at      timestamptz,
    unique (conversation_id, seq),
    unique (conversation_id, client_message_id)
);
create index ix_message_pending on message (created_at) where status = 'PENDING';

create table message_source (
    id             bigint generated always as identity primary key,
    message_id     uuid         not null references message (id),
    position       int          not null,
    source         varchar(40)  not null,
    external_id    varchar(100) not null,
    title          text         not null,
    url            text         not null,
    quote          varchar(500),
    source_version varchar(60),
    retrieved_at   timestamptz  not null,
    unique (message_id, position)
);
```

- 출처는 그래프 링크가 아니라 **답변한 시점의 값으로 복사**한다. 그래프가 갱신돼도 예전 답변의 근거는 그대로여야 한다.
- 로그인은 3단계지만 `user_id`는 지금 넣는다. 그때까지는 `CurrentUserProvider` 인터페이스의 `local` 구현이 개발용 사용자를 돌려준다. 3단계에서 구현만 바꾼다.

### 5.2 API

| 메서드 | 경로 | 하는 일 |
| --- | --- | --- |
| POST | `/api/conversations` | 새 대화 |
| GET | `/api/conversations?cursor=&size=` | 내 대화 목록, 최근 순 |
| PATCH | `/api/conversations/{id}` | 제목 변경 |
| DELETE | `/api/conversations/{id}` | 삭제(표시만) |
| GET | `/api/conversations/{id}/messages?beforeSeq=&size=` | 메시지와 출처. 위로 올리며 이전 것 불러오기 |
| POST | `/api/conversations/{id}/messages` | 질문 보내기. `202`와 답변 메시지 ID 반환 |
| GET | `/api/messages/{id}` | 답변 상태 확인 |

목록은 커서 방식으로 나눈다. 기준은 `(last_message_at, id)`다.

### 5.3 답변 처리 순서

**[제안]** 질문을 저장하고 바로 `202`를 돌려준 뒤 뒤에서 답을 만든다. 답변이 느려도 요청 연결을 잡고 있지 않고, 사용자가 창을 닫아도 답이 남는다. 화면은 1초 간격으로 상태를 확인한다. 글자가 흘러나오는 방식(SSE)은 연동 뒤에 붙인다.

1. 대화 행을 잠그고(`for update`) 다음 `seq`로 사용자 메시지와 `PENDING` 답변을 함께 저장한다.
2. 커밋된 뒤 뒤쪽 작업을 시작한다. 커밋 전에 시작하면 메시지를 못 찾을 수 있다.
3. 근거를 찾는다. 없으면 AI 서버를 부르지 않고 `NO_EVIDENCE`로 끝낸다.
4. 트랜잭션 없이 AI 서버를 부른다.
5. 답변, 출처, 모델 버전, 지연 시간을 한 트랜잭션으로 저장한다. `PENDING`일 때만 바꾼다.

**실패 처리**

- 같은 `clientMessageId`로 다시 보내면 새로 만들지 않고 기존 답변 ID를 돌려준다.
- AI 서버 시간 초과나 오류는 `FAILED`와 `error_code`로 남긴다. 사용자가 다시 시도할 수 있게 한다.
- 앱이 죽어 오래 `PENDING`으로 남은 답변은 `FAILED`로 바꾼다.
- 동시에 처리하는 답변 수에 상한을 둔다. AI 서버의 GPU는 하나일 가능성이 크다.

### 5.4 완료 기준

- [ ] 대화를 만들고 질문한 뒤 앱을 재시작해도 대화와 출처가 그대로 보인다
- [ ] 같은 질문을 동시에 두 번 보내도 메시지가 한 쌍만 생긴다
- [ ] 한 대화에 동시에 질문 10개를 보내도 `seq`가 겹치지 않는다
- [ ] stub이 지연, 오류, 근거 없음을 낼 때 각각 맞는 상태로 끝난다
- [ ] 다른 사용자의 대화 ID로 조회하면 `404`다
- [ ] 메시지 1만 건이 있는 대화의 첫 화면 조회 시간을 잰다

---

## 6. 3단계: 로그인·역할 구분

**[확정]** 역할은 조사자, 승인자, 관리자 셋이다.

| 기능 | 조사자 | 승인자 | 관리자 |
| --- | :-: | :-: | :-: |
| 그래프 조회, 내 채팅 | O | O | O |
| 조사 요청 (이후) | O | O | X |
| 보고서 승인 (재현 쪽과 연동) | X | O | X |
| 사용자 관리, 수집 실행 | X | X | O |

위 표의 권한 배분은 **[제안]**이다. 다른 사람의 채팅은 관리자도 볼 수 없게 시작한다.

**[제안] 세션 쿠키를 쓴다.** 세션은 PostgreSQL에 저장한다.

- 역할을 바꾸거나 계정을 막으면 바로 반영된다. 승인 권한이 있는 서비스라 이 점이 중요하다.
- JWT는 만료 전까지 권한 회수가 어렵고, 서버가 하나인 지금은 얻는 것이 적다.
- 쿠키 방식이므로 CSRF 방어를 끄지 않는다. 쿠키에는 `HttpOnly`, `Secure`, `SameSite`를 건다.

| 메서드 | 경로 | 권한 |
| --- | --- | --- |
| POST | `/api/auth/login`, `/api/auth/logout` | 모두 / 로그인 |
| GET | `/api/auth/me` | 로그인 |
| POST | `/api/admin/users` | 관리자 |
| PATCH | `/api/admin/users/{id}` (역할, 사용 여부) | 관리자 |

- 회원가입은 만들지 않는다. 관리자가 계정을 만든다. 첫 관리자는 환경변수로 만든다.
- 비밀번호는 Spring Security의 `DelegatingPasswordEncoder` 기본값으로 저장한다.
- 로그인 실패 응답은 아이디가 없는 경우와 비밀번호가 틀린 경우를 구분하지 않는다. 실패 횟수를 제한한다.

### 완료 기준

- [ ] 역할 세 개와 비로그인 상태로 모든 API를 부르는 권한 표 테스트가 있다
- [ ] 계정을 막으면 이미 로그인한 세션도 다음 요청부터 거부된다
- [ ] CSRF 토큰 없는 변경 요청이 거부된다
- [ ] `local` 개발용 사용자가 다른 프로필에서 동작하지 않는다

---

## 7. AI 서버와 주고받는 형식

**[제안] 재현과 합의해야 한다.** 로드맵 0단계에서 정하기로 한 항목(질문, 답변, 출처 목록, 모델 버전, 지연 시간)을 담았다. 합의 전에는 `AiAnswerClient` 인터페이스와 stub으로 개발한다.

요청 `POST {AI_BASE_URL}/v1/answers`

```json
{
  "requestId": "7b1f...",
  "question": "비소세포폐암 임상 중 중단된 것과 이유를 알려줘",
  "history": [{"role": "USER", "content": "..."}, {"role": "ASSISTANT", "content": "..."}],
  "evidence": [
    {
      "evidenceId": "E1",
      "type": "TRIAL",
      "externalId": "NCT00000000",
      "title": "...",
      "text": "상태 TERMINATED. 중단 이유: ...",
      "source": "clinicaltrials_gov",
      "sourceVersion": "2027-01-05",
      "url": "https://clinicaltrials.gov/study/NCT00000000"
    }
  ]
}
```

응답

```json
{
  "requestId": "7b1f...",
  "status": "ANSWERED",
  "answer": "... [E1]",
  "citedEvidenceIds": ["E1"],
  "modelVersion": "...",
  "latencyMs": 4210
}
```

- `status`는 `ANSWERED` 또는 `NO_EVIDENCE`다. 처리 실패는 HTTP 오류로 돌려준다.
- 백엔드는 `citedEvidenceIds`가 자기가 보낸 목록에 있는지 검사한다. 없는 번호는 저장하지 않고 로그로 남긴다. 모델이 출처를 지어내는 것을 여기서 막는다.
- `ANSWERED`인데 인용이 하나도 없으면 어떻게 할지 재현과 정한다.
- 시간 제한은 연결 2초, 응답 60초로 시작하고 실측 뒤에 고친다. 연결 실패만 한 번 재시도한다. 시간 초과는 재시도하지 않는다. 같은 질문이 GPU를 두 번 쓰게 된다.

---

## 8. 연동 준비와 최소 화면

1. `compose.yaml` 하나로 백엔드까지 실행
2. OpenAPI 문서와 예시 요청 파일
3. `AI_BASE_URL`만 바꾸면 stub에서 실제 서버로 전환
4. 최소 화면: 로그인, 대화 목록, 대화, 근거 카드. 홈과 대시보드 내용은 아직 정해지지 않았다

화면은 이 저장소가 아니라 별도 저장소에 만든다. **[제안]**

---

## 9. 측정

개선 전 값을 먼저 재고 하나씩만 바꾼다. 결과는 데이터 양, 실행 환경과 함께 `docs/measurements.md`에 남긴다.

| 무엇을 | 어떻게 | 왜 |
| --- | --- | --- |
| 전체 수집과 증분 수집 시간 | 실행 이력의 시작·끝 | 증분의 효과 |
| 그래프 반영 속도 | 한 건씩과 500건 묶음 비교 | 묶음 처리의 효과 |
| 질문 3번 조회 시간 | Neo4j와 PostgreSQL 조인을 같은 데이터로 비교 | 그래프 DB를 쓴 이유의 근거 |
| 임상-약 연결 비율과 정확도 | 표본 20건 직접 비교 | 근거의 신뢰도 |
| 메시지 목록 p95 | 1만 건 대화, 인덱스 유무 비교 | 채팅 조회 성능 |

Neo4j가 PostgreSQL보다 느리게 나올 수도 있다. 그러면 그대로 적고, 그래도 쓸 이유가 있는지 판단한다.

---

## 10. 일정 (제안)

로드맵에는 1단계 끝이 1월 24일(일정표)과 1월 20일(단계 제목) 두 가지로 적혀 있다. 빠른 쪽인 20일에 맞췄다.

| 기간 | 할 일 |
| --- | --- |
| 12/30 | 0단계 뼈대 |
| 12/31 ~ 1/3 | ClinicalTrials.gov 원본 수집, Open Targets 파일 열 이름 확인 |
| 1/4 (월) | 정기 회의에서 그래프 모델과 AI 요청·응답 형식 검토 |
| 1/5 ~ 1/10 | 그래프 반영, 조회 API, PubMed, 완료 기준 확인 |
| 1/11 ~ 1/15 | 채팅 기록 |
| 1/16 ~ 1/18 | 로그인·역할 |
| 1/19 ~ 1/20 | 연동 준비 |

늦어지면 PubMed와 `ASSOCIATED_WITH`부터 뒤로 미룬다. 임상, 약, 질병, 표적 연결만 있어도 질문 1·2·3·5는 답할 수 있다.

---

## 11. 재현과 정할 것

1. **그래프 모델**: 4.4의 노드와 관계, 첫 질병을 비소세포폐암으로 하는 것
2. **요청·응답 형식**: 7장. 특히 근거 검색을 백엔드가 해서 보내는 방식이 맞는지
3. **MVP의 데이터**: 로드맵 1단계에는 openFDA 회수 기록이 적혀 있고, 회의에서는 지식그래프를 먼저 하기로 했다. 회수 기록은 MVP 이후로 두었다
4. **근거가 없을 때 웹 검색**: 로드맵에는 있다. 누가 만들고 언제 넣을지. MVP에서는 "근거 없음"으로 끝낸다
5. **로그인 연동**: 재현이 만든 검토·승인 화면이 이 백엔드의 로그인을 쓰는지
6. **두 부분을 잇는 지점**: 약 노드를 연결점으로 두고 품질 예시를 아스피린에서 먹는 항암제로 바꾸는 안. 약 → 제조번호 → 시험 결과 → 이탈 조사로 이어진다. MVP에서는 구현하지 않는다

---

## 12. 이용 조건

- ClinicalTrials.gov: 화면에 출처와 데이터 기준일을 표시하고, 내용을 바꿨으면 밝힌다.
- Open Targets: 플랫폼 데이터는 CC0지만 ChEMBL 등 일부 원천은 조건이 다르다. README에 출처 목록을 둔다.
- PubMed: 초록을 대량으로 다시 싣지 않는다.
- KEGG, OMIM, DisGeNET, DrugBank 전체판은 이용 조건 때문에 쓰지 않는다.

---

## 13. 참고

- ClinicalTrials.gov API: https://clinicaltrials.gov/data-api/api
- Open Targets 데이터셋: https://platform-docs.opentargets.org/data-access/datasets
- Open Targets 변경 기록: https://platform-docs.opentargets.org/release-notes
- Open Targets 임상 데이터 설명: https://platform-docs.opentargets.org/drug/clinical-report
- Open Targets API 코드: https://github.com/opentargets/platform-api-nextgen
- Neo4j 지원 버전: https://support.neo4j.com/s/article/115013134648-Neo4j-Supported-Versions
