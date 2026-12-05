# Playwright End-to-End Testing Plan

This document describes the plan for adding [Playwright for Java](https://playwright.dev/java/) browser tests to
OMOP Annotator. It is a living record: update the task checklists as work lands, log any departure from the plan
under [Deviations](#deviations), and note every repository change under [Change log](#change-log).

## Background

Almost everything worth testing in a browser is a Vue component (`src/main/resources/frontend/components`) that
renders data from the external OMOP data source. That data is sensitive and can't be used in tests or committed to
the repository. **The e2e tests therefore run against an OMOP database that the tests create themselves, using a
schema and synthetic data stored in this repository.** Tests never connect to a real OMOP data source.

This is practical because:

- **The OMOP queries are portable.** All OMOP repository queries (`repository/omop/*`) are JPQL; none is native SQL.
- **Mapping drift gets caught.** The OMOP persistence unit uses `ddl-auto=validate` (`HibernateProperties`). A test
  schema that follows the OHDSI CDM DDL makes every e2e run check the entity mappings against a real CDM schema.
- **The team already uses fake data.** The Karma unit tests use made-up data (`frontend/test/example-data.js`).

The design follows the Playwright work in the `ogenda` project (`src/test/java/org/octri/ogenda/e2e`, the `e2e`
Maven profile and the `java-playwright.yaml` shared workflow). Read that project's README section "End-to-end tests
(Playwright)" for the patterns reused here.

## Decisions

| # | Decision | Choice | Notes |
|---|---|---|---|
| D1 | Playwright binding | **Playwright for Java** | Matches ogenda and the shared `java-playwright.yaml` CI workflow. Tests are JUnit 5 `*IT` classes run by Failsafe. |
| D2 | OMOP test database | **Oracle**, via the Testcontainers Oracle Free module (`gvenzl/oracle-free` image) | Covers the Oracle path used in production. See [Oracle considerations](#oracle-considerations). |
| D3 | Shared support code | **Copy from ogenda** | `PlaywrightExtension` and the `e2e.support.authlib` package are copied in. They will move into a shared library later; keep the copies close to the originals to make that easy. |
| D4 | App (writable) test database | MySQL 8.4 Testcontainer | The same engine as production and as ogenda. |
| D5 | Source of OMOP test data | Synthetic data committed to the repo, as a fixed seed only | No real or de-identified patient data, ever. A per-test builder was dropped because the app never writes OMOP data (see [When the index changes](#when-the-index-changes)). |

## Architecture overview

```
JUnit 5 + Failsafe (mvn -Pe2e verify)
 └─ @OmopAnnotatorE2eTest
     ├─ Spring Boot app on a random port (table-based login, LDAP off)
     │   ├─ app.datasource.*  → MySQL 8.4 Testcontainer (Flyway migrations)
     │   └─ omop.datasource.* → Oracle Free Testcontainer (schema.sql + seed.sql)
     ├─ PlaywrightExtension        → shared browser; one page per test; trace and screenshot on failure
     ├─ TestAccountSessionExtension → seeded account and logged-in session for each role
     └─ AppFixtures (app repositories + Indexer) → baseline topics, pools, pool entries; search index built once
```

## Phase 1: Test infrastructure

Goal: the app starts in a test against both containers, and a logged-out access test passes.

- [ ] **`pom.xml`**
  - Add the test-scoped dependencies `com.microsoft.playwright:playwright`, `spring-boot-testcontainers`, and the
    Testcontainers MySQL and Oracle Free modules. Use the Testcontainers version that Spring Boot 4 manages; module
    artifact names changed in Testcontainers 2.x, so check them against the version Boot brings in.
  - Add a `playwright.version` property.
  - Add an `e2e` profile that runs `**/e2e/**/*IT.java` through `maven-failsafe-plugin`, copied from ogenda.
    Surefire never picks up `*IT` classes, so `mvn test` and `mvn package` are unaffected.
  - Webpack already runs in the normal build (`frontend-maven-plugin`), so `verify` serves current bundles.
- [ ] **Copy support code from ogenda** (D3) into `src/test/java/org/octri/omop_annotator/e2e`:
  - `PlaywrightExtension.java`
  - `support/authlib/*` (`TestAccount`, `TestAccountSeeder`, `TestAccountSession`, `TestAccountSessionExtension`)
  - Change only package names and anything app-specific. Record any other change under [Deviations](#deviations).
- [ ] **`TestContainerConfig`** (test configuration) with a MySQL 8.4 container and an Oracle Free container.
- [ ] **`@OmopAnnotatorE2eTest`** meta-annotation, modelled on ogenda's `@OctriE2eTest`:
  - `@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@Tag("e2e")`, `@ExtendWith(PlaywrightExtension.class)`
  - table-based login on, LDAP off, `octri.authentication.account-message-email` set
  - **Use `@DynamicPropertySource`, not `@ServiceConnection`, for the datasources.** `@ServiceConnection` only fills
    `spring.datasource.*`, but this app binds `app.datasource.*` (`ApplicationDataSourceConfiguration`) and
    `omop.datasource.*` (`OmopDataSourceConfiguration`). Set:
    - `app.datasource.url/username/password/driver-class-name` from the MySQL container
    - `omop.datasource.url/username/password/driver-class-name` from the Oracle container
    - `omop.hibernate.dialect=org.hibernate.dialect.OracleDialect`, plus `omop.hibernate.default-schema` and
      `omop.hibernate.physical-naming-strategy` if needed (see [Oracle considerations](#oracle-considerations))
    - `omop.data.refreshDate` set to a fixed date, so displayed ages are predictable
    - `search.backend-directory-root` set to a new, empty directory for each run (e.g.
      `target/e2e-search-indices/<run id>`), never the default `search_indices` (see
      [Hibernate Search index](#hibernate-search-index))
    - `spring.config.import=` (empty), so a developer's `dev.properties` is never loaded (see Phase 4)
  - Every e2e class uses exactly this annotation, so all classes share one cached application context.
- [ ] **First tests**
  - `UnauthenticatedAccessIT`: protected pages (e.g. `judge/...`, `admin/dashboard`) redirect to the login page.
  - A smoke test that the context starts, which proves Oracle schema validation passes.

## Phase 2: Synthetic OMOP data

Goal: a small, reviewable, deterministic OMOP dataset that is the only source of OMOP data, indexed once.

- [ ] **Schema: `src/test/resources/omop/schema.sql`**
  - Taken from the OHDSI CDM v5.4 **Oracle** DDL, cut down to the tables that are mapped in
    `domain/omop`: `person`, `visit_occurrence`, `condition_occurrence`, `drug_exposure`, `measurement`,
    `observation`, `procedure_occurrence`, `note`, `concept`, `provider`, `care_site`.
  - Keep the CDM column names and types so `ddl-auto=validate` is a meaningful check. Record the CDM version and
    source URL in a header comment.
- [ ] **Base seed: `src/test/resources/omop/seed.sql`**, loaded when the container starts. Planned scenarios:
  - **P1, typical patient:** several visits of different types, each with conditions, drugs, measurements,
    observations, procedures and notes.
  - **P2, sparse patient:** one visit, few related rows, nulls in optional columns (e.g. no visit end date).
  - **P3, search patient:** notes and concept names containing known marker words (e.g. `zebrafish`) for the
    visit filter tests, covering both the SQL `LIKE` path and the Hibernate Search (note) path.
  - **P4, markup patient:** field values containing HTML and `<script>`-like strings. `VisitList`,
    `VisitRelatedList`, `NoteList` and `PoolSummary` render data with `v-html`, so tests should pin down how that
    markup renders.
  - **P5, no visits.**
  - **P6, not in any pool:** has visits and notes but is left out of every baseline pool, so it is never
    indexed. Used to check the "not indexed yet" state and the index administration tests.
  - **P7, volume and text edge cases:** hundreds of measurements, very long notes, Unicode. These were planned
    for a per-test builder, but they belong in the seed because the app never adds OMOP data.
- [ ] **No per-test OMOP builder for now.** The app never writes OMOP rows, so the fixed seed matches production
  and is the only source of OMOP data. Rows added per test would also need re-indexing. Add a
  `JdbcTemplate`-based `OmopFixtures` builder only if a real need comes up (e.g. scale tests too large for the
  seed), and record it under [Deviations](#deviations).
- [ ] **App-side fixtures: `e2e/support/AppFixtures.java`**
  - Creates annotation schemas and labels, topic sets, topics, pools and pool entries through the app
    repositories (as ogenda's `LookupListIT` does). `PoolEntry.documentId` refers to the seeded person IDs.
  - Display configuration rows already come from Flyway migrations; tests that change them restore them.
  - Creates the baseline pool entries for the indexed seed people and builds the search index once per
    application context through the production `Indexer`, waiting until it has finished. The index is required on
    every judge page, not only for search; see [Hibernate Search index](#hibernate-search-index).
- [ ] **Rules for synthetic data** (also enforced in PR review):
  - **Concept IDs** are 2,000,000,000 or above, the range OMOP reserves for local concepts. Don't copy licensed
    vocabulary content into the repository.
  - **Names** are obviously fake: "Test Provider Alpha", "Synthetic Care Site 1".
  - **Dates** are set relative to the fixed `omop.data.refreshDate`.
  - **No real, de-identified or "realistic-looking" patient data**, including text copied from real notes.

## Phase 3: Tests

In priority order. Entry scripts and routes are noted where known.

- [ ] **Judging** (`judge.js`, `/judge/pool/{poolId}/topic/{topicId}`): navigating pools and topics;
  `JudgmentShell` loads a pool entry; `PersonSummary` shows demographics and the age calculated from `refreshDate`.
- [ ] **OMOP browsing** (`OmopBrowser`, `VisitList`, `VisitTimeline`, `VisitRelatedList`, `GroupedList`,
  `NoteList`): the seeded visits and timeline render; selecting a visit loads that visit's conditions, drugs
  (grouped), measurements (grouped), observations, procedures and notes; the sparse and no-visit patients show the
  right placeholder states.
- [ ] **Visit filtering:** filtering by procedure, condition, observation, measurement and medication (SQL `LIKE`)
  and by note and "any" (Hibernate Search) narrows the visit list to the expected visits. The "With Data" filter
  shows exactly the visits that have related rows (Hibernate Search).
- [ ] **Search index administration** (`/admin/search_indexing`): starting a job records its status and person
  count and makes the search work; deleting the index empties the search results; both are refused while a job is
  running. Uploading a pool entry for P6 doesn't make P6 searchable until indexing is run again (current
  behavior; see [When the index changes](#when-the-index-changes)). This class rebuilds the baseline index when
  it finishes.
- [ ] **Judgments and pins** (`EntryJudgment`, `JudgeEntry`, `PinControl`): a saved judgment survives a reload;
  pins can be created and deleted; changing another user's pin is refused (`ForbiddenException`).
- [ ] **Display configuration:** hiding a column or turning a filter on changes the rendered tables.
- [ ] **Markup handling:** the P4 values render as the team decides they should, and no injected script runs.
- [ ] **Administration:** `AdminDashboard` and `PoolSummary` (`/admin/dashboard`), `PoolMerge`
  (`/admin/pool/merge`), annotation schema pages (`judge-control.js`, `annotation-admin.js`); access differs
  between the judge and admin roles.
- [ ] **Optional mocked tier:** a few tests that use `page.route()` to serve JSON fixtures for
  `/data/api/person/**`, for error and loading states (server errors, slow responses, spinners) that a real
  database can't easily produce. Keep this tier small; the full-stack tests are where most of the value is.

## Phase 4: Keeping real data out

- [ ] **Fail fast:** the e2e setup stops the run if `omop.datasource.url` doesn't point at the Testcontainers
  Oracle instance.
- [ ] **No `dev.properties`:** `application.properties` contains `spring.config.import=optional:dev.properties`,
  which could pull in a developer's real OMOP settings. The e2e annotation blanks out that import (Phase 1).
- [ ] **Keep away from local search indexes:** a developer's `search_indices/` directory may hold a Lucene index
  built from real OMOP data, including note text. The tests must never read, purge or write it (see
  [Hibernate Search index](#hibernate-search-index)), and CI must never upload a search index directory.
- [ ] **Failure artifacts:** traces and screenshots (`target/playwright-java`) are uploaded from CI. They are safe
  only because the tests can see nothing but synthetic data. State this in the README, and never add a mode that
  runs these tests against a configured OMOP source.

## Phase 5: CI and documentation

- [ ] Add a `run-playwright-tests` job to `.github/workflows/test-build.yaml` using
  `OHSU-OCTRI/shared-workflows/.github/workflows/java-playwright.yaml@main` with `java_version: '21'`. It needs no
  secrets; Testcontainers needs only Docker on the runner. Check that the runner can pull the Oracle Free image and
  that the job's time limit allows for Oracle's startup.
- [ ] Add an end-to-end testing section to `README.md`, adapted from ogenda's: running the tests, configuration
  settings (`e2e.browser`, `e2e.headless`, `e2e.slow-mo`, `e2e.output-dir`), opening traces, and the rules for
  synthetic data.
- [ ] Update `CHANGELOG.md`.
- [ ] Later and out of scope: move the existing docker-compose test database (port 3307) to Testcontainers.

## Oracle considerations

Choosing Oracle for the OMOP container (D2) raises these points. Resolve each one during Phase 1 or 2 and record
the outcome here or under [Deviations](#deviations).

- **Image and startup time.** Oracle Free images are large and slower to start than MySQL or Postgres. Prefer a
  slim or fast-start tag (e.g. `gvenzl/oracle-free:23-slim-faststart`). Check that it runs on Apple Silicon
  developer machines and on the CI runner. If startup is a problem, consider Testcontainers reuse for local runs.
- **Identifier case.** Oracle folds unquoted identifiers to upper case. Check whether schema validation passes
  with the default naming strategy, or whether
  `org.octri.omop_annotator.hibernate.UpperSnakeCaseTablesPhysicalNamingStrategy` is needed (see `RUNNING.md`).
- **Schema and user.** Decide whether the OMOP tables live in the container's application user schema or a
  separate schema set with `omop.hibernate.default-schema`.
- **Numeric types.** `OmopTypeContributor` works around Postgres `NUMERIC` columns and does nothing on Oracle.
  Check that the Oracle CDM `FLOAT`/`NUMBER` columns validate against the entities' `Float` fields.
- **SQL dialect in seed files.** Write `seed.sql` in Oracle SQL: `DATE '…'` and `TIMESTAMP '…'` literals or
  `TO_DATE`, single-row `INSERT` statements or `INSERT ALL`, and no MySQL backticks. Check how the init script is
  run (Testcontainers `withInitScript` or the image's init directory) and how it splits statements.
- **Large text.** `note.note_text` is a `CLOB` in the Oracle CDM DDL; check that it validates against the entity
  mapping (`length = Integer.MAX_VALUE`) and works with Hibernate Search indexing.
- **Licence.** Oracle Database Free may be used for development and testing; confirm this is acceptable for CI use.

## Hibernate Search index

OMOP Annotator keeps a Lucene full-text index of `VisitOccurrence` and the related rows embedded in it (conditions,
observations, procedures, measurements, notes, drugs, provider, care site). The index affects the test setup in
the ways below. Code references are to the state of the repository when this section was written.

### What depends on the index

| Feature | Endpoint | Code path | Without an index |
|---|---|---|---|
| "With Data" visit filter, loaded on **every** judge page | `GET /data/api/person/summary/{id}/visits_with_data` | `OmopBrowser.loadPerson` → `CustomVisitOccurrenceRepositoryImpl.findAllWithData` | Returns `[]` with no error; no visit counts as having data |
| Note filter | `.../visits/filter/note?name=` | `searchNotes` | No matches |
| "Any" filter | `.../visits/filter/any?name=` | `search` | No matches |
| Condition, procedure, observation, measurement, medication filters | `.../visits/filter/{entity}?name=` | JPQL `LIKE` queries | Unaffected |

So the index isn't only a search concern. **Most `OmopBrowser` tests give wrong results, without failing loudly,
unless the base seed has been indexed.** Treat indexing as part of the base setup, not something only search
tests do.

### How the index behaves

- **Stored on disk.** The location is `search.backend-directory-root`, by default the relative path
  `search_indices` (`application.properties`, `SearchConfig`). The index schema is created when the app starts;
  the index stays empty until the `Indexer` runs.
- **Not updated by direct database writes.** Hibernate Search only indexes changes made through the OMOP entity
  manager. The seed script inserts rows with SQL, so those rows are never indexed automatically.
- **Indexing runs in the background.** `Indexer.indexPersistedData` starts `MassIndexer` batches with `start()` and
  returns at once. Completion is recorded later by setting the `SearchIndexJob` status to `COMPLETE` or `FAILED`.
  `SearchIndexJobController.initIndex` (`/admin/search_indexing/start`) works the same way.
- **Every indexing job wipes the whole index first.** The first batch uses `purgeAllOnStart(true)`. Only visits of
  the given person IDs are re-indexed (`reindexOnly("e.person.id in (...)")`); the admin endpoint passes the
  distinct `PoolEntry.documentId` values.
- **Batching for Oracle.** Person IDs are split into batches of `search-indexing.batch-size` (900) because Oracle
  allows at most 1,000 values in an `IN` list.
- **Text analysis.** The `@FullTextField`s use the default analyzer, and queries use `simpleQueryString`.
  `PersonController.wildcardQueryValue` turns a trailing `%` into `*`. Matches are on whole lower-cased tokens,
  with prefix matching only through `*`.

### When the index changes

A review of the services and controllers (2026-12-04) found that **the app never creates or changes OMOP rows in
its intended code paths, so it never produces new documents to index.** The index changes only when an
administrator acts:

- **No writes from the OMOP services.** The services in `service/omop/*` only read. The repositories in
  `repository/omop/*` are used only by those services, `PersonController`, `PoolEntryUploadService` (which only
  checks that a person exists) and the search repository. None of them calls `save`, `delete`, `persist`, `merge`
  or an `@Modifying` query.
- **Only two places touch the index.** `Indexer` and `CustomVisitOccurrenceRepositoryImpl`, which only queries.
  The `Indexer` is called only by `SearchIndexJobController`:
  - `/admin/search_indexing/start` wipes the index and re-indexes every person referred to by a pool entry;
  - `/admin/search_indexing/delete_index` empties the index.
- **New pool entries aren't indexed.** Uploading pool entries (`PoolEntryUploadService`) or merging pools doesn't
  index the new people. Their "With Data" filter and their note and "any" searches return nothing until an
  administrator re-runs indexing. This is current behavior; tests should record it, not work around it.
- **The index matches the OMOP refresh cycle.** OMOP data is a fixed snapshot (`omop.data.refreshDate`), so in
  production the index is rebuilt only after a data refresh or after new pools are added.
- **Exception: the REST endpoints for OMOP repositories.** The OMOP repositories are exported by Spring Data REST
  under `/api/*`. They are the only way OMOP rows could be written from the app (see [Findings outside the
  plan](#findings-outside-the-plan)). Nothing in the UI uses them, and the e2e tests shouldn't depend on them.

**What this simplifies.** The test index can mirror production: built once, from a fixed dataset, by the
production `Indexer`, and never changed by ordinary tests. There is no need for per-test incremental indexing or
a helper that indexes without wiping. The approach below reflects this.

### What this means for the test setup

1. **A separate index directory for each run.** Set `search.backend-directory-root` to a new directory under
   `target/` for each run (Phase 1). This:
   - keeps tests away from a developer's `search_indices/`, which may hold an index of real OMOP data (Phase 4);
   - avoids leftover documents from a previous run whose seed or fixture rows had different contents;
   - avoids Lucene lock conflicts with a locally running app or a second test JVM.

   Delete the directory when the run ends, or leave it to `mvn clean`; it holds only synthetic data.
2. **Put every scenario that needs the index in the fixed seed, and index it once.** Because the app never adds
   OMOP documents, all OMOP data that search or "With Data" tests rely on goes in `seed.sql`; none is added per
   test. Once per application context, a shared fixture:
   1. creates the baseline topic set, topics, pool and **one pool entry for each indexed seed person**, matching
      production, where only people in pools are indexed;
   2. calls `Indexer.indexPersistedData` with a `SearchIndexJob` (the production path) and polls the job until it
      is `COMPLETE`, failing on `FAILED` or a timeout.

   Leave one seeded person (P6) out of every baseline pool, so tests can check the "in OMOP but not indexed" state.
3. **Ordinary tests treat the index as read-only.** Tests may create their own pools and pool entries for already
   seeded people. That doesn't change the index, just as in production. Only index administration tests start or
   delete indexing jobs, and they:
   - live in a single test class;
   - finish in a state the other tests can rely on, by re-running the baseline indexing and waiting for it.
4. **No running jobs between tests.** `SearchIndexJobController` refuses to start or delete while a job is
   `STARTED`. A fixture that leaves a job unfinished, or a failure that leaves one `STARTED`, blocks later tests.
   Fixtures wait for completion, and a clean-up step marks any leftover `STARTED` job as failed.
5. **Seed data written for the analyzer.** Search scenario P3 needs:
   - marker words that are single tokens and appear in exactly one visit per field (note text, condition name,
     provider name, care site name, `visit_source_value`);
   - a mixed-case marker to show matching ignores case;
   - a prefix case (`zebra%` → `zebra*`);
   - a word that appears in a different person's data, to check results are limited to one person;
   - visits with no related rows and visits with only one kind of related row, for the "With Data" filter.
6. **Test multiple batches cheaply.** Use a small `search-indexing.batch-size` (e.g. 2) in a dedicated test, so
   the batching and first-batch-only purge are covered without seeding 900+ people. That test changes a Spring
   property, so it needs its own application context. Weigh this against the shared-context rule in Phase 1 before
   adding it.
7. **Oracle details to check** (with [Oracle considerations](#oracle-considerations)): `MassIndexer` loading with
   `idFetchSize(150)` and four loader threads against the Oracle container's connection pool; `note_text` `CLOB`
   values being loaded and indexed; and the `IN`-list batching.
8. **Indexing time.** The base seed is small and is indexed once per application context, so indexing should take
   seconds. Record how long it takes here once measured.

## Findings outside the plan

Issues found while reviewing the code for this plan. They aren't part of the e2e work, but they may need their
own tickets.

- **OMOP repositories exposed through Spring Data REST** (found 2026-12-04).
  - **What:** every repository in `repository/omop/*` has `@RepositoryRestResource`, so the OMOP entities are
    served under `/api/*` (`spring.data.rest.base-path=api`), e.g. `/api/person`, `/api/note`,
    `/api/visit_occurrence`.
  - **Reads skip the audit log:** request auditing (`DataRequestAuditingAspect`) only covers `service.omop.*`, and
    `repository/omop/package-info.java` already warns against using the repositories directly.
  - **Writes are allowed:** `SecurityConfiguration` lets any authenticated user send `POST`, `PUT` and `PATCH`
    (with a CSRF token). Writes succeed if the OMOP database account can write; `RUNNING.md` describes the OMOP
    database as read-only, but that depends on how each site sets up its account. Such writes would also be
    picked up by Hibernate Search's automatic indexing.
  - **Status:** to be confirmed against a running instance. Not fixed here. A possible fix is
    `@RepositoryRestResource(exported = false)` on the OMOP repositories. Once fixed, an e2e or MockMvc test could
    check that `/api/person` and similar paths return 404 or are refused.

## Deviations

Record any departure from the plan above: what changed, why, and when.

| Date | Section | Deviation | Reason |
|---|---|---|---|
| | | | |

## Change log

Record repository changes made under this plan: what changed, where, and the PR or commit.

| Date | Change | Files | PR / commit |
|---|---|---|---|
| 2026-12-04 | Added this plan | `PLAYWRIGHT.md` | |
| 2026-12-04 | Added the Hibernate Search index review; updated Phases 1–4 to match | `PLAYWRIGHT.md` | |
| 2026-12-04 | Reviewed services and controllers for index updates: the app never writes OMOP data. Simplified the plan (fixed seed only, indexed once; no per-test OMOP builder or incremental indexing; added seed people P6 and P7). Added "Findings outside the plan". | `PLAYWRIGHT.md` | |
