# Playwright E2E Testing Plan

**Status:** plan approved; Phase 1 not started. Update this line as phases complete.

This is the living plan for adding [Playwright for Java](https://playwright.dev/java/) browser tests to OMOP
Annotator. Tick checklist items as work lands. Record any departure from the plan under [Deviations](#deviations),
and every repository change under [Change log](#change-log).

## Goal and constraints

Most of what needs browser testing is Vue components (`src/main/resources/frontend/components`) that render
**sensitive medical data** from an external OMOP database. That data can't be used in tests or committed. So:

- **No real OMOP source, ever.** Tests run against an OMOP database created as part of the testing infrastructure
  (Testcontainers), using a schema and **synthetic** data committed to this repository.
- **Why this is feasible:**
  - All OMOP queries are JPQL; there is no native SQL.
  - The OMOP persistence unit uses `ddl-auto=validate`, so a CDM-faithful test schema also checks the entity
    mappings on every run.
  - The app never writes OMOP data (see [Hibernate Search index](#hibernate-search-index)), so a fixed seed
    matches production.
- **Reference implementation:** the sibling project `../ogenda`. Its `src/test/java/org/octri/ogenda/e2e`, its
  `e2e` Maven profile, the "End-to-end tests (Playwright)" section of its README, and its
  `.github/workflows/test-build.yaml`.

## Decisions

| # | Decision | Choice and reason |
|---|---|---|
| D1 | Binding | **Playwright for Java**: JUnit 5 `*IT` classes run by Failsafe, as in ogenda. ogenda tried a Node implementation and removed it. |
| D2 | OMOP test database | **Oracle**, via the Testcontainers Oracle Free module (`gvenzl/oracle-free`), to match production. See [Oracle](#oracle). |
| D3 | Support code | **Copy from ogenda**; it moves to a shared library later. Keep the copies close to the originals. |
| D4 | App test database | MySQL 8.4 Testcontainer (same as production and ogenda). |
| D5 | OMOP test data | **A fixed synthetic seed only.** No per-test OMOP rows: the app never writes OMOP data, and rows added per test would need re-indexing. |
| D6 | Search index | **Built once per application context** by the production `Indexer`; ordinary tests treat it as read-only. See [Hibernate Search index](#hibernate-search-index). |

## Architecture

```
mvn -Pe2e verify  (Failsafe runs **/e2e/**/*IT.java)
└─ @OmopAnnotatorE2eTest   (every e2e class uses it → one shared Spring context)
   ├─ Spring Boot app, random port, table-based login, LDAP off
   │  ├─ app.datasource.*  → MySQL 8.4 container (Flyway)
   │  └─ omop.datasource.* → Oracle Free container (omop/schema.sql + omop/seed.sql)
   ├─ PlaywrightExtension          shared browser; a page per test; trace and screenshot on failure
   ├─ TestAccountSessionExtension  seeded account and logged-in session per role
   └─ AppFixtures                  baseline topics/pools/pool entries; builds the search index once
```

Test code goes in `src/test/java/org/octri/omop_annotator/e2e` (support code under `e2e/support/...`). Test
resources go in `src/test/resources/omop/`.

## Phase 1: Infrastructure

Done when the app starts against both containers and a logged-out access test passes.

- [ ] **`pom.xml`:**
  - Add test-scoped `com.microsoft.playwright:playwright` (`playwright.version` property),
    `spring-boot-testcontainers`, and the Testcontainers MySQL and Oracle Free modules.
  - Use the Testcontainers version Spring Boot 4 manages. Module names changed in Testcontainers 2.x, so check them.
  - Copy ogenda's `e2e` profile, which runs Failsafe on `**/e2e/**/*IT.java`. Surefire skips `*IT`, so `mvn test`
    and `mvn package` are unaffected. Webpack already runs in the build, so the Vue bundles are current.
- [ ] **Copy from ogenda:** `PlaywrightExtension` and `support/authlib/*` (`TestAccount`, `TestAccountSeeder`,
  `TestAccountSession`, `TestAccountSessionExtension`). Change only packages and app-specific details; record any
  other change as a deviation.
- [ ] **`TestContainerConfig`**, with a MySQL 8.4 container and an Oracle Free container.
- [ ] **`@OmopAnnotatorE2eTest`**, modelled on ogenda's `@OctriE2eTest`:
  - `@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@Tag("e2e")`, `@ExtendWith(PlaywrightExtension.class)`.
  - Table-based login on, LDAP off, and `octri.authentication.account-message-email` set.
  - **Use `@DynamicPropertySource`, not `@ServiceConnection`.** `@ServiceConnection` only fills
    `spring.datasource.*`, but this app binds `app.datasource.*` (`ApplicationDataSourceConfiguration`) and
    `omop.datasource.*` (`OmopDataSourceConfiguration`). Set:
    - `app.datasource.*` and `omop.datasource.*` (URL, user name, password, driver) from the containers;
    - `omop.hibernate.dialect=org.hibernate.dialect.OracleDialect`, and `omop.hibernate.default-schema` or
      `omop.hibernate.physical-naming-strategy` if needed (see [Oracle](#oracle));
    - a fixed `omop.data.refreshDate`, because displayed ages are calculated from it;
    - `search.backend-directory-root` set to a new directory for each run (e.g. `target/e2e-search-indices/<run id>`),
      never the default `search_indices`;
    - `spring.config.import=` (empty), so a developer's `dev.properties` (which may hold real OMOP credentials) is
      never loaded.
- [ ] **Fail fast:** stop the run if `omop.datasource.url` doesn't point at the Oracle container.
- [ ] **First tests:** `UnauthenticatedAccessIT` (protected pages redirect to the login page), and a test that the
  context starts, which proves Oracle schema validation passes.

## Phase 2: Synthetic OMOP data and fixtures

- [ ] **`omop/schema.sql`:** the OHDSI CDM v5.3 **Oracle** DDL, cut down to the mapped tables: `person`,
  `visit_occurrence`, `condition_occurrence`, `drug_exposure`, `measurement`, `observation`,
  `procedure_occurrence`, `note`, `concept`, `provider`, `care_site`. Keep the CDM column names and types. Put the
  CDM version and source URL in a header comment.
- [ ] **`omop/seed.sql`:** loaded when the container starts; the only source of OMOP data. The seed people:

  | ID | Scenario | In baseline pool / indexed |
  |---|---|---|
  | P1 | Typical: several visit types, each with conditions, drugs, measurements, observations, procedures, notes | Yes |
  | P2 | Sparse: one visit, few related rows, nulls in optional columns (e.g. no visit end date) | Yes |
  | P3 | Search: marker words for the filter tests (see the requirements below) | Yes |
  | P4 | Markup: HTML and `<script>`-like strings in the fields shown with `v-html` (`VisitList`, `VisitRelatedList`, `NoteList`, `PoolSummary`) | Yes |
  | P5 | No visits | Yes |
  | P6 | Has visits and notes, but **is in no baseline pool, so is never in the baseline index** | **No** |
  | P7 | Volume and text edge cases: hundreds of measurements, very long notes, Unicode | Yes |

  **P3 requirements** (the index uses the default analyzer and `simpleQueryString`, so matches are on whole
  lower-cased tokens, with prefixes only through `*`):
  - single-token markers (e.g. `zebrafish`), each in exactly one visit per field: note text, condition, procedure,
    observation, measurement and drug names, provider, care site, `visit_source_value`;
  - a mixed-case marker, to show matching ignores case;
  - a prefix case: `zebra%` becomes `zebra*` (`PersonController.wildcardQueryValue`);
  - a marker that also appears in another person's data, to check results are limited to one person;
  - visits with no related rows, and visits with only one kind of related row, for the "With Data" filter.
- [ ] **Synthetic data rules** (also check them in PR review):
  - **Concept IDs** are 2,000,000,000 or above (the OMOP range for local concepts). No licensed vocabulary content.
  - **Names** are obviously fake ("Test Provider Alpha", "Synthetic Care Site 1").
  - **Dates** are set relative to the fixed `refreshDate`.
  - **No real, de-identified or realistic-looking patient data**, including text copied from real notes.
- [ ] **`e2e/support/AppFixtures`**, run once per context:
  - Using the app repositories (as ogenda's `LookupListIT` does), create an annotation schema with labels, a topic
    set, topics, and a pool with one pool entry (`PoolEntry.documentId`) for each indexed seed person: every
    person except P6.
  - Then build the index (see [Hibernate Search index](#hibernate-search-index), "Test setup rules").
  - Display configuration rows already come from Flyway; tests that change them restore them.

## Phase 3: Tests (in priority order)

- [ ] **Judging** (`judge.js`, `/judge/pool/{poolId}/topic/{topicId}`): navigating pools and topics;
  `JudgmentShell` loads a pool entry; `PersonSummary` shows demographics and the age calculated from `refreshDate`.
- [ ] **Browsing** (`OmopBrowser`, `VisitList`, `VisitTimeline`, `VisitRelatedList`, `GroupedList`, `NoteList`):
  visits and timeline render; selecting a visit loads its conditions, drugs and measurements (both grouped),
  observations, procedures and notes; P2 and P5 show the right placeholder states.
- [ ] **Filtering:** the procedure, condition, observation, measurement and medication filters (SQL `LIKE`) and
  the note and "any" filters (index) narrow the visits as expected. "With Data" (index) shows exactly the visits
  that have related rows.
- [ ] **Judgments and pins** (`EntryJudgment`, `JudgeEntry`, `PinControl`): a saved judgment survives a reload;
  pins can be created and deleted; changing another user's pin is refused (`ForbiddenException`).
- [ ] **Display configuration:** hiding a column or turning a filter on changes the rendered tables.
- [ ] **Markup (P4):** values render as the team decides they should, and no injected script runs.
- [ ] **Administration:** `/admin/dashboard` (`AdminDashboard`, `PoolSummary`), `/admin/pool/merge`
  (`PoolMerge`), the annotation schema pages (`judge-control.js`, `annotation-admin.js`), and the difference in
  access between the judge and admin roles.
- [ ] **Search index administration** (`/admin/search_indexing`), all in **one class**:
  - starting a job records its status and person count; deleting the index empties search results; both are
    refused while a job is `STARTED`;
  - uploading a pool entry for P6 doesn't make P6 searchable until indexing is run again (current behavior);
  - when finished, it deletes any pool entries it created and rebuilds the baseline index.
- [ ] **Optional mocked tier:** a few tests that use `page.route()` to serve JSON for `/data/api/person/**`, to
  reach error and loading states (server errors, slow responses, spinners). Keep it small.

## Phase 4: CI and documentation

- [ ] Add a `run-playwright-tests` job to `.github/workflows/test-build.yaml` using
  `OHSU-OCTRI/shared-workflows/.github/workflows/java-playwright.yaml@main` with `java_version: '21'`. It needs no
  secrets. Check that the runner can pull the Oracle Free image and that the time limit allows for Oracle startup.
- [ ] Add an e2e section to `README.md`, adapted from ogenda's: how to run, the `e2e.*` settings (`browser`,
  `headless`, `slow-mo`, `output-dir`), opening traces, and the synthetic data rules. State that failure traces
  and screenshots (`target/playwright-java`, uploaded by CI) are safe only because the tests see nothing but
  synthetic data.
- [ ] Update `CHANGELOG.md`.

## Rules for keeping real data out (apply to every phase)

1. Never point the tests at a configured OMOP source, and never add a mode that does. The fail-fast check and the
   blanked `spring.config.import` enforce this.
2. Never read, purge or write the default `search_indices/` directory. A developer's copy may hold an index of real
   note text. Never upload an index directory from CI.
3. No real or realistic-looking patient data in any committed file, log or fixture.

## Hibernate Search index

The app keeps a Lucene index of `VisitOccurrence`, with its conditions, observations, procedures, measurements,
notes, drugs, provider and care site embedded. The findings below are from code review on 2026-12-04.

**What uses it.** Without an index, these return no results and raise **no error**:

| Feature | Endpoint (`/data/api/person/summary/{id}/...`) | Code |
|---|---|---|
| "With Data" filter, loaded on **every judge page** | `visits_with_data` | `OmopBrowser.loadPerson` → `CustomVisitOccurrenceRepositoryImpl.findAllWithData` |
| Note filter | `visits/filter/note?name=` | `searchNotes` |
| "Any" filter | `visits/filter/any?name=` | `search` |

The other filters use JPQL `LIKE` and don't need the index. **So most browsing tests give wrong results, without
failing, unless the seed is indexed.**

**How it behaves:**
- **Stored on disk** at `search.backend-directory-root` (default `search_indices`). The app creates the index
  schema at startup, but the index stays empty until the `Indexer` runs.
- **Hibernate Search enables automatic indexing, but unused in practice.** OMOP data saved through Hibernate would
  reindex the affected visits, but the app never does that. SQL insertions (e.g. the test seed) do not trigger indexing.
- **The app never writes OMOP data.** `service/omop/*` only reads, and no OMOP repository caller saves, deletes or
  modifies anything. The one exception is the Spring Data REST endpoints in [Findings](#findings-outside-the-plan).
- **Only `SearchIndexJobController` changes the index:**
  - `/admin/search_indexing/start` → `Indexer.indexPersistedData(job, personIds)`, where `personIds` are the
    distinct `PoolEntry.documentId` values;
  - `/admin/search_indexing/delete_index` → `Indexer.deleteIndex()`;
  - both are refused while a job is `STARTED`.
- **Every indexing job deletes all documents first** (`purgeAllOnStart(true)` on the first batch), then indexes
  only the given people's visits. This purge does not remove the index files: if Lucene can't read the existing index 
  format then it must be deleted manually. See `UPGRADING.md`. Test rule 1 (a new directory for each run) avoids this.
- **Indexing runs in the background.** `indexPersistedData` returns immediately; the `SearchIndexJob` status
  later becomes `COMPLETE` or `FAILED`.
- **Batching:** person IDs are split into batches of `search-indexing.batch-size` (900), because Oracle allows at
  most 1,000 values in an `IN` list.
- **Uploading or merging pools doesn't index the new people;** an administrator must re-run indexing. This matches
  production, where the OMOP data is a fixed snapshot and is re-indexed only after a refresh or new pools.

**Test setup rules:**
1. **A new index directory for each run** under `target/`. This avoids real-data indexes, leftover documents
   from earlier runs, and Lucene lock conflicts with a local app or another JVM.
2. **Build the index once per context** in `AppFixtures`, after the baseline pool entries exist: call
   `Indexer.indexPersistedData` with a new `SearchIndexJob` (the production path), then poll until it is
   `COMPLETE`. Fail on `FAILED` or a timeout.
3. **Ordinary tests treat the index as read-only.** They may create pools for seed people, but must not start or
   delete indexing. Only the index administration class does that, and it restores the baseline (Phase 3).
4. **Never leave a job `STARTED`,** because that blocks later starts and deletes. Fixtures wait for completion; a
   clean-up step marks any leftover `STARTED` job as `FAILED`.
5. **Measure indexing time** once it is implemented and note it here. It should take seconds.

**Deferred:** testing multiple batches (e.g. `search-indexing.batch-size=2`) needs a property override, which
means a second Spring context. That breaks the single-context rule, so cover batching outside the browser suite
(e.g. a non-Playwright integration test), or decide later and record a deviation.

## Oracle

Resolve each of these during Phases 1–2, and record the outcome here or as a deviation.

- [ ] **Image:** large and slow to start; prefer `gvenzl/oracle-free:*-slim-faststart`. Check Apple Silicon and
  the CI runner. Consider Testcontainers reuse for local runs.
- [ ] **Identifier case:** Oracle stores unquoted names in upper case. Check whether validation needs
  `org.octri.omop_annotator.hibernate.UpperSnakeCaseTablesPhysicalNamingStrategy` (see `RUNNING.md`).
- [ ] **Schema:** decide whether the OMOP tables live in the container user's schema or a separate one
  (`omop.hibernate.default-schema`).
- [ ] **Numeric types:** `OmopTypeContributor` only handles Postgres. Check that the Oracle CDM `FLOAT`/`NUMBER`
  columns validate against the entities' `Float` fields.
- [ ] **Seed SQL dialect:** `DATE '…'` and `TIMESTAMP '…'` literals or `TO_DATE`, single-row `INSERT`s or
  `INSERT ALL`, no backticks. Check how the init script is run and how its statements are split.
- [ ] **`note.note_text` is a `CLOB`:** check that it validates against the entity (`length = Integer.MAX_VALUE`)
  and that it indexes.
- [ ] **Indexer load:** check `MassIndexer` (`idFetchSize(150)`, 4 loader threads) against the container's
  connection pool.
- [ ] **Licence:** confirm Oracle Database Free is acceptable for CI use.

## Findings outside the plan

Not part of this work; they may need their own tickets.

- **OMOP repositories are exposed through Spring Data REST** (2026-12-04; not yet confirmed on a running
  instance).
  - Every `repository/omop/*` interface has `@RepositoryRestResource`, so the entities are served under `/api/*`
    (e.g. `/api/person`, `/api/note`).
  - Reads there skip `DataRequestAuditingAspect`, which only covers `service.omop.*`.
  - `SecurityConfiguration` lets any authenticated user send `POST`, `PUT` and `PATCH` (with CSRF). Writes would
    succeed if the OMOP account can write, and would be indexed automatically.
  - A possible fix is `@RepositoryRestResource(exported = false)`, followed by a test that `/api/person` is refused.
  - E2E tests must not use these endpoints.

## Deviations

Departures from the plan above: what changed, and why.

| Date | Section | Deviation | Reason |
|---|---|---|---|

## Change log

Repository changes made under this plan.

| Date | Change | Files | PR / commit |
|---|---|---|---|
| 2026-12-04 | Plan written: decisions D1–D6, review of the search index and of OMOP writes (fixed seed, index built once), Oracle checklist, findings | `PLAYWRIGHT.md`, `CLAUDE.md`, `README.md` (section on editing the plan) | |
| 2026-12-08 | Clarified automatic indexing and index purge behavior | `PLAYWRIGHT.md` | |
