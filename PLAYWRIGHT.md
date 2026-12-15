# Playwright E2E Testing Plan

**Status:** plan rebuilt 2026-12-14 around synthetic local data; Phase 1 not started. Update as phases complete.

Living plan for [Playwright for Java](https://playwright.dev/java/) browser tests, starting with synthetic data for
local development. Read [Motivations](#motivations) first: every decision, phase and deviation cites them (M1–M6).
Tick items as work lands; record departures under [Deviations](#deviations) and repository changes under
[Change log](#change-log). Abandoned approaches: [archive](docs/archive/oa-205-real-data-safeguards.md).

## Motivations

- **M1 Real patient data stays in production.** No developer machine, test, CI run or AI tool handles it;
  synthetic data should be used everywhere, except the production environment.
- **M2 Confidence in the UI.** Browser tests cover the Vue components that render OMOP data.
- **M3 Real code paths.** Tests exercise the app's own code, not test-only stand-ins: OMOP queries run unchanged
  against a CDM schema, and the test index is built by the app's `Indexer` from synthetic data.
- **M4 OCTRI patterns.** Follow `../ogenda` (`src/test/java/org/octri/ogenda/e2e`, the `e2e` Maven profile, its
  README's "End-to-end tests (Playwright)" section, `.github/workflows/test-build.yaml`), so support code can move to
  a shared library.
- **M5 Developer norms.** Running the app and the tests locally should be simple: no special Spring profiles,
  startup guards or local credential files.
- **M6 Test performance.** The e2e suite is fast enough to run often: containers start and the index is built once per
  run, in one shared Spring context.

## Goals and constraints

- **Synthetic OMOP data locally and in tests** (M1). Feasible because:
  - all OMOP queries are JPQL (no native SQL), and the OMOP code is database-agnostic (M3);
  - `ddl-auto=validate` on the OMOP unit means a CDM-faithful schema also checks the entity mappings (M3);
  - the app never writes OMOP data (see [Hibernate Search index](#hibernate-search-index)), so a fixed dataset
    matches production behavior.
- **Startup order** (fact, 2026-12-08): the app builds both data sources from `app.datasource.*` and
  `omop.datasource.*` while the web server starts (Tomcat → Spring Security → authlib `UserRepository` →
  `omopEntityManagerFactory` → `omopDataSource`; the index root via `SearchConfig`). Test settings must be in
  place before the context refreshes. `@ServiceConnection` (fills only `spring.datasource.*`) and
  `DynamicPropertyRegistrar` beans (apply too late) don't work. See [O1](#open-decisions).
- **Known gap** (M3): production OMOP runs on SQL Server, tests on PostgreSQL. JPQL keeps queries unchanged, but
  dialect-specific behavior isn't covered.

## Decisions

| # | Decision | Choice and reason | Serves |
|---|---|---|---|
| D1 | Binding | **Playwright for Java**: JUnit 5 `*IT` classes run by Failsafe, as in ogenda (which dropped a Node attempt). | M2, M4 |
| D2 | OMOP database (local and test) | **PostgreSQL**, official `postgres` image by tag: the OMOP code is database-agnostic; native on Apple Silicon; the existing synthetic dataset is PostgreSQL. See [PostgreSQL](#postgresql). | M1, M3, M5 |
| D3 | Support code | **Copy from ogenda**, close to the originals; it moves to a shared library later. | M4 |
| D4 | App test database | MySQL 8.4 Testcontainer, as in production and ogenda. | M3, M4 |
| D6 | Search index | **Built once per run** by the app's `Indexer`; read-only for ordinary tests. See [Hibernate Search index](#hibernate-search-index). | M3, M6 |

## Open decisions

Each is decided at the start of its phase, with the user; then move it to Decisions and add a Deviations row if
the plan changes.

| # | Question | Known options | Serves | Phase |
|---|---|---|---|---|
| O1 | How do test settings reach the context before refresh (see [constraints](#goals-and-constraints)), and how is one shared context enforced? | `@DynamicPropertySource` in a base class every `*IT` extends, checked by a reflection test (worked; see archive); a custom `ContextCustomizer` behind annotations (keeps ogenda's annotation-only shape); change how the app configures its data sources | M4, M6 | 2 |
| O2 | Where does the e2e seed come from, and what data rules apply? (Was D5/D7.) | Derived from the shared synthetic dataset (Phase 1); generated offline with Synthea + ETL-Synthea; either plus hand-written edge cases | M1, M3, M5 | 3 |

## Architecture

```
mvn -Pe2e verify  (Failsafe runs **/e2e/**/*IT.java)
└─ one shared Spring context (wiring: O1)
   ├─ containers: MySQL (app, Flyway) and PostgreSQL (OMOP schema + seed)
   ├─ PlaywrightExtension          from ogenda: shared browser; page per test; trace and screenshot on failure
   ├─ TestAccountSessionExtension  from ogenda: seeded account and logged-in session per role
   └─ fixtures                     baseline topics, pools and pool entries; builds the index once
```

Tests go in `src/test/java/org/octri/omop_annotator/e2e`, resources in `src/test/resources/omop/`.

## Phase 1: Synthetic local data

Make synthetic data the default for local development, so no developer needs real data or special setup (serves
M1, M5). Brief by design: the steps depend on the existing dataset.

- [ ] **Share the dataset.** Another developer has a PostgreSQL synthetic OMOP dataset; they choose how to export
      and distribute it (don't commit it if large). Prefer a format the Phase 3 test containers can also load.
- [ ] **Confirm it can be shared** (M1): generated, not de-identified; consider vocabulary licensing across team.
- [ ] **Run it locally:** a PostgreSQL container loaded with it (Compose service or documented command).
- [ ] **Decouple the repository from production sources:**
  - `env.sample` and `docker-compose.yml` default to the local synthetic OMOP.
  - `application.properties`' `optional:dev.properties` import: drop it, or keep it for synthetic-only settings.
  - `README.md` describes local development with the synthetic default; `RUNNING.md` (deployment) points to `README.md`
    for local configuration and mostly describes production configuration.
  - one-time clean-up note: remove real OMOP credentials from `.env` and `dev.properties`, and delete
    `search_indices/` and `docker_data/` built from real data.
- [ ] **Update `CLAUDE.md`'s sensitive-data rules** to match.

## Phase 2: e2e infrastructure

Run the real app in browser tests against synthetic containers, using ogenda's patterns, with one shared context
(serves M2–M6). Done when the app starts against both containers and initial tests pass.

- [ ] **Resolve O1.**
- [ ] **`pom.xml`:** test-scoped `playwright`, `spring-boot-testcontainers`, and the Testcontainers MySQL and PostgreSQL
      modules at the Boot-managed version. Copy ogenda's `e2e` profile.
- [ ] **Copy from ogenda:** `PlaywrightExtension`, `support/authlib/*` and `@OctriE2eTest` (random port, table
      login on, LDAP off, `octri.authentication.account-message-email`). Change only packages and app details.
- [ ] **Containers:** MySQL 8.4 and PostgreSQL 17, by tag.
- [ ] **`omop/schema.sql`:** the mapped CDM v5.3 tables (`person`, `visit_occurrence`, `condition_occurrence`,
      `drug_exposure`, `measurement`, `observation`, `procedure_occurrence`, `note`, `concept`, `provider`,
      `care_site`) copied verbatim from OHDSI's v5.3.2 PostgreSQL DDL without the schema prefix; the OMOP container's
      init script. Header: CDM version and source URL. Needed here because `ddl-auto=validate` needs the tables.
- [ ] **Test OMOP settings:** `omop.datasource.*`, `omop.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect`,
      a fixed `omop.data.refreshDate` (ages are calculated from it), and `search.backend-directory-root` = a new
      directory per run under `target/` (isolation: no leftovers or Lucene lock conflicts).
- [ ] **First tests:** protected pages redirect to login when logged out; an admin can open admin pages; Spring Data
      REST `/api/*` returns 404 (OA-207; M1: no unaudited OMOP access); the context starts (proves schema
      validation); every e2e class shares the one context (M6).

## Phase 3: e2e seed and fixtures

Synthetic OMOP data and app fixtures that exercise the real queries and search index (serves M1, M3). Detail waits
for O2.

- [ ] **Resolve O2**, including the data rules (concept IDs and names, licences, dates relative to `refreshDate`).
- [ ] **Seed** covering these scenarios (IDs assigned then):
  - typical: several visit types with all related row types;
  - sparse: one visit, few rows, nulls in optional columns;
  - search markers (see [index](#hibernate-search-index)): single lower-cased tokens per indexed field, a mixed-case
    and a prefix case (`zebra%` → `zebra*`, `PersonController.wildcardQueryValue`), a marker shared across people,
    visits with no or one kind of related row for "With Data";
  - HTML and `<script>` strings in `v-html` fields;
  - no visits;
  - has visits but in no baseline pool, so never indexed;
  - volume: hundreds of measurements.
- [ ] **Fixtures**, once per run: via the app repositories (like ogenda's `LookupListIT`), an annotation schema
      with labels, a topic set, topics, and a pool with an entry per seed person except the unindexed one; then build
      the index ([setup rules](#hibernate-search-index)). Display configuration comes from Flyway; tests that change it
      restore it.

## Phase 4: Core tests (in priority order)

Cover the judging UI's main workflows (serves M2). With Phase 2's tests, this is the CI suite.

- [ ] **Judging** (`judge.js`, `/judge/pool/{poolId}/topic/{topicId}`): an entry loads; `PersonSummary` shows
      demographics and age from `refreshDate`.
- [ ] **Browsing** (`OmopBrowser`, `VisitList`, `VisitTimeline`, `VisitRelatedList`, `GroupedList`): visits and
      related rows render; sparse and empty people show placeholders.
- [ ] **Filtering:** "With Data", "any" within one person, and a `LIKE` filter.
- [ ] **Judgments** (`EntryJudgment`, `JudgeEntry`): a saved judgment survives a reload.

## Phase 5: CI and documentation

Run the suite in CI with OCTRI's shared workflow, and document running instructions (serves M2, M4, M5).

- [ ] CI job using `OHSU-OCTRI/shared-workflows/.github/workflows/java-playwright.yaml@main`, `java_version: '21'`,
      no secrets.
- [ ] README e2e section, adapted from ogenda's: running, `e2e.*` settings, traces, and that uploaded traces and
      screenshots are safe only because all data is synthetic. The first run downloads Chromium (~190 MiB) with
      progress hidden by Failsafe; document pre-installing it (`com.microsoft.playwright.CLI install chromium`).
- [ ] **Record suite runtime** locally and in CI, next to indexing time (M6).
- [ ] Update `CHANGELOG.md`.

## Phase 6: Clinical notes

Cover note display and note search with synthetic note text (serves M2, M3). The text's source depends on O2.

- [ ] Notes covering `NoteList.vue` `preview`/`expand`: shorter than, exactly and longer than `previewSize`; very
      long; Unicode; markup; a search marker.
- [ ] Re-check Phase 4: notes change "With Data" and "any" results.

## Phase 7: Extended tests (optional)

Broaden UI coverage beyond the core workflows (serves M2). Candidates; scope when the phase starts:

- remaining `LIKE` filters; prefix and mixed-case markers;
- pins (`PinControl`), including another user's pin refused;
- display configuration changing the tables;
- administration pages (dashboard, pool merge, annotation schemas) and judge vs. admin access;
- search index administration in **one class**, restoring the baseline index afterwards;
- markup rendering (no script runs);
- a small mocked tier (`page.route()`) for error and loading states;
- note rendering and note search.

## Rules for keeping real data out

M1 applies to every phase.

1. Never point tests or local development at a real OMOP source, or add a mode that does.
2. Never upload an index or database from CI; until Phase 1 is done, treat existing `search_indices/` and
   `docker_data/` as real.
3. No real or de-identified patient data in any committed file, log or fixture.

## Hibernate Search index

A Lucene index of `VisitOccurrence` with its conditions, observations, procedures, measurements, notes, drugs,
provider and care site embedded. From code review, 2026-12-04.

**What uses it.** Without an index these return nothing and raise **no error**:

| Feature | Endpoint (`/data/api/person/summary/{id}/...`) | Code |
|---|---|---|
| "With Data" filter, loaded on **every judge page** | `visits_with_data` | `OmopBrowser.loadPerson` → `CustomVisitOccurrenceRepositoryImpl.findAllWithData` |
| Note filter | `visits/filter/note?name=` | `searchNotes` |
| "Any" filter | `visits/filter/any?name=` | `search` |

Other filters use JPQL `LIKE`. **Unless the seed is indexed, most browsing tests give wrong results without
failing.** The index uses the default analyzer and `simpleQueryString`: whole lower-cased tokens, prefixes only via
`*`.

**How it behaves:**

- **On disk** at `search.backend-directory-root` (default `search_indices`). The schema is created at startup;
  the index stays empty until the `Indexer` runs.
- **Automatic indexing is on but unused:** it reacts only to OMOP saves through Hibernate, which the app never
  makes. SQL inserts (the seed) aren't indexed.
- **The app never writes OMOP data** (`service/omop/*` only reads; Spring Data REST removed in OA-207).
- **Only `SearchIndexJobController` changes the index:** `/admin/search_indexing/start` →
  `Indexer.indexPersistedData(job, personIds)` (distinct `PoolEntry.documentId`s);
  `/admin/search_indexing/delete_index` → `Indexer.deleteIndex()`. Both are refused while a job is `STARTED`.
- **Each job purges all documents first** (`purgeAllOnStart(true)`), then indexes the given people. The purge
  keeps the files, so an unreadable old format must be deleted by hand (`UPGRADING.md`).
- **Runs in the background:** the `SearchIndexJob` later becomes `COMPLETED` or `FAILED`.
- **Batches** of `search-indexing.batch-size` (900), for databases that limit `IN` lists.
- **Uploading or merging pools doesn't index new people;** an admin re-runs indexing, as in production.

**Test setup rules:**

1. **A new index directory per run** under `target/`.
2. **Build once per run**, after the baseline pool entries: `Indexer.indexPersistedData` with a new
   `SearchIndexJob`, then poll for `COMPLETED`. Fail on `FAILED` or timeout.
3. **Ordinary tests treat the index as read-only.** Only the index administration class starts or deletes
   indexing, and it restores the baseline.
4. **Never leave a job `STARTED`** (it blocks starts and deletes).
5. **Measure indexing time** and note it here; expect seconds.

**Deferred:** testing several batches (e.g. `batch-size=2`) needs a second context. Cover it outside the browser
suite, or decide later and record a deviation.

## PostgreSQL

Record outcomes here or as deviations. Checked 2026-12-11 on the abandoned branch (schema only, no data).

- [ ] **Image:** `postgres:17`, by tag. Still to check: CI. Consider container reuse locally.
- [x] **Identifier case:** unquoted CDM names fold to lower case; the default naming validates.
- [x] **Schema:** `public`; `omop.hibernate.default-schema` left blank.
- [x] **Numeric types:** CDM `NUMERIC` columns (`quantity`, `value_as_number`, `range_*`) validate against `Float`
      through `OmopTypeContributor`.
- [ ] **Seed loading:** order of init scripts after `schema.sql`; format depends on O2.
- [ ] **`note.note_text` `TEXT`:** validates against `length = Integer.MAX_VALUE`? indexes?
- [ ] **Indexer load:** `MassIndexer` (`idFetchSize(150)`, 4 loader threads) vs. the connection pool.
- [x] **Licence:** PostgreSQL License; no restrictions in CI.

## Findings outside the plan

Not part of this work; may need tickets.

- **OMOP repositories were exposed through Spring Data REST** (2026-12-04; fixed in OA-207, #235): entities under
  `/api/*`, unaudited, writable by any authenticated user. Phase 2 adds a regression test.
- **Stale docs** (2026-12-08): `README.md` gives the old indexing URL `/admin/search/init_index` (now the Search
  Indexing page, `/admin/search_indexing/`); `src/test/resources/test-application.properties` sets
  `spring.datasource.url`, which the app doesn't read, and nothing loads it.
- **`NoteList` preview/expand disagree at exactly `previewSize`** (2026-12-08): `preview` adds the "…" icon, but
  `expand` adds the collapse icon only when longer.

## Deviations

| Date | Section | Deviation | Reason |
|---|---|---|---|
| 2026-12-08 | Architecture | `@OmopAnnotatorE2eTest` split into `@OctriE2eTest` and app-specific OMOP setup | M4: keep the ogenda copy close (D3). |
| 2026-12-08 | Phases | Core tests first; notes and other tests in later phases | M2, M5: smaller first pass, validated in CI first. |
| 2026-12-08 | Phases | `omop/schema.sql` moved to the infrastructure phase | M3: `ddl-auto=validate` needs the tables before the app starts. |
| 2026-12-11 | D2 | OMOP database Oracle Free → PostgreSQL | M3: Oracle didn't match production (SQL Server) and the code is database-agnostic; M5: official multi-arch image; M6: fast start. |
| 2026-12-14 | Whole plan | Rebuilt: synthetic local data is Phase 1; real-data safeguards (profile `local`, startup guards, digest pins) dropped; [archive](docs/archive/oa-205-real-data-safeguards.md) | M1 by removing real data locally instead of guarding it; M5: the safeguards added friction. Team decision. |
| 2026-12-14 | Decisions | D5/D7 (Synthea seed, data rules) reopened as O2; property wiring is O1, not a fixed design | A shared synthetic dataset now exists (M5); past implementation shouldn't be assumed. |
| 2026-12-14 | Whole plan | Motivations added; decisions, phases and deviations cite them | Developers lacked the context behind individual lines. |

## Change log

| Date | Change | Files | PR / commit |
|---|---|---|---|
| 2026-12-04 | Plan written: D1–D6, search index and OMOP write review, Oracle checklist, findings | `PLAYWRIGHT.md`, `CLAUDE.md`, `README.md` | #233, `d854fa1` |
| 2026-12-08 | Clarified automatic indexing and index purge | `PLAYWRIGHT.md` | #233, `ab75905` |
| 2026-12-08 | Revised: annotation split, Synthea seed (D7), notes deferred, tests phased; shortened throughout | `PLAYWRIGHT.md`, `CLAUDE.md` | #233, `3ab7a32`, `70e864a` |
| 2026-12-08 – 12-14 | Phase 1 infrastructure and real-data safeguards on `oa-205-playwright-setup`; abandoned | see [archive](docs/archive/oa-205-real-data-safeguards.md) | #233, #237 |
| 2026-12-14 | Rebuilt from `70e864a` on `oa-205-new-plan` (merged `main`): motivations, open decisions, synthetic local data first; archive; `CLAUDE.md` plan rules | `PLAYWRIGHT.md`, `docs/archive/oa-205-real-data-safeguards.md`, `CLAUDE.md`, `README.md` |  |
| 2026-12-14 | Review of phases against motivations: M5 clarified (runtime configuration); Phase 1 dataset check, credential clean-up, `RUNNING.md` kept; SQL Server gap; runtime recorded (M6) | `PLAYWRIGHT.md` |  |
