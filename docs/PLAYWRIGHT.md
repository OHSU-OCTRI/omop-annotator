# Playwright E2E Testing Plan

**Status:** Phase 1 done 2026-12-08, re-verified on PostgreSQL 2026-12-11, approved in review; Phase 4 safeguards
doc done early; Spring Data REST finding fixed (OA-207). Ready to merge; Phase 2 next. Update as phases complete.

Living plan for [Playwright for Java](https://playwright.dev/java/) browser tests. Tick items as work lands; record
departures under [Deviations](#deviations) and repository changes under [Change log](#change-log).

## Goal and constraints

The Vue components (`src/main/resources/frontend/components`) render **sensitive medical data** from an external
OMOP database, which can't be used in tests or committed. So:

- **No real OMOP source, ever.** Tests use a Testcontainers OMOP database with a committed schema and **synthetic**
  data. This is feasible because:
  - all OMOP queries are JPQL (no native SQL);
  - `ddl-auto=validate` on the OMOP unit means a CDM-faithful schema also checks the entity mappings;
  - the app never writes OMOP data (see [Hibernate Search index](#hibernate-search-index)), so a fixed seed
    matches production.
- **Reference implementation:** `../ogenda`: `src/test/java/org/octri/ogenda/e2e`, the `e2e` Maven profile, the
  README's "End-to-end tests (Playwright)" section and `.github/workflows/test-build.yaml`.

## Decisions

| # | Decision | Choice and reason |
|---|---|---|
| D1 | Binding | **Playwright for Java**: JUnit 5 `*IT` classes run by Failsafe, as in ogenda (which dropped a Node attempt). |
| D2 | OMOP test database | **PostgreSQL** Testcontainer (official `postgres` image): the OMOP code is database-agnostic; native on Apple Silicon; ETL-Synthea writes Postgres. See [PostgreSQL](#postgresql). |
| D3 | Support code | **Copy from ogenda**, close to the originals; it moves to a shared library later. |
| D4 | App test database | MySQL 8.4 Testcontainer, as in production and ogenda. |
| D5 | OMOP test data | **A fixed, committed synthetic seed**: generated offline by Synthea + ETL-Synthea, plus hand-written edge cases. No per-test OMOP rows (the app never writes OMOP data, and new rows would need re-indexing). |
| D6 | Search index | **Built once per context** by the production `Indexer`; read-only for ordinary tests. See [Hibernate Search index](#hibernate-search-index). |
| D7 | Data rules | Synthea output accepted as-is (including real public facility names). Concepts hybrid: real IDs for open vocabularies, the rest local. Notes hand-written, in Phase 5. See [data rules](#phase-2-synthetic-omop-data-and-fixtures). |

## Architecture

```
mvn -Pe2e verify  (Failsafe runs **/e2e/**/*IT.java)
└─ AbstractE2eTest   (every e2e *IT extends it → one shared Spring context)
   ├─ @DynamicPropertySource  starts the static containers; sets app.datasource.* → MySQL (Flyway) and
   │                          omop.datasource.* → PostgreSQL (schema.sql + seed-*.sql), dialect, fixed refreshDate,
   │                          per-run index dir. See E2E-CONTAINER-PROPERTIES.md
   ├─ @OctriE2eTest         from ogenda: random port, table login, LDAP off, PlaywrightExtension
   ├─ @MockOmopDataSource   fail-fast guards (no dev.properties, OMOP URL, index dir)
   ├─ PlaywrightExtension          shared browser; page per test; trace and screenshot on failure
   ├─ TestAccountSessionExtension  seeded account and logged-in session per role
   └─ AppFixtures                  baseline topics, pools and pool entries; builds the index once
```

Tests go in `src/test/java/org/octri/omop_annotator/e2e` (support code in `e2e/support/`), resources in
`src/test/resources/omop/`.

## Phase 1: Infrastructure

Done when the app starts against both containers and a logged-out access test passes.

- [x] **`pom.xml`:** test-scoped `com.microsoft.playwright:playwright` (`playwright.version` property),
  `spring-boot-testcontainers`, and the Testcontainers MySQL and PostgreSQL modules, at the Boot-managed version
  (module names changed in 2.x). Copy ogenda's `e2e` profile (Failsafe on `**/e2e/**/*IT.java`); Surefire skips
  `*IT`, so `mvn test`/`package` are unaffected.
- [x] **Copy from ogenda:** `PlaywrightExtension` and `support/authlib/*` (`TestAccount`, `TestAccountSeeder`,
  `TestAccountSession`, `TestAccountSessionExtension`). Change only packages and app details.
- [x] **`TestContainerConfig`:** MySQL 8.4 and PostgreSQL 17 containers, by tag.
- [x] **`@OctriE2eTest`**, copied from ogenda: `@SpringBootTest(RANDOM_PORT)`, `@Tag("e2e")`,
  `@ExtendWith(PlaywrightExtension.class)`, table login on, LDAP off, `octri.authentication.account-message-email`,
  MySQL container. Expected change: `@ServiceConnection` fills only `spring.datasource.*`, so `AbstractE2eTest`
  maps `app.datasource.*` with `@DynamicPropertySource` (see Deviations).
- [x] **`omop/schema.sql`:** CDM v5.3 **PostgreSQL** DDL for the mapped tables (`person`, `visit_occurrence`,
  `condition_occurrence`, `drug_exposure`, `measurement`, `observation`, `procedure_occurrence`, `note`, `concept`,
  `provider`, `care_site`), copied verbatim from OHDSI's v5.3.2 DDL without the schema prefix; the OMOP
  container's init script. Header: CDM version and source URL.
- [x] **`AbstractE2eTest`** (carries both annotations) and **`@MockOmopDataSource`**: a `@DynamicPropertySource`
  method in the base class (see [E2E-CONTAINER-PROPERTIES.md](E2E-CONTAINER-PROPERTIES.md)) sets:
  - `omop.datasource.*`;
  - `omop.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect` (no `default-schema` or naming strategy
    needed; see [PostgreSQL](#postgresql));
  - `omop.data.refreshDate` = the Synthea reference date (ages are calculated from it);
  - `search.backend-directory-root` = a new directory per run (e.g. `target/e2e-search-indices/<run id>`).

  `src/main/resources/dev.properties` (possibly real credentials) is imported as a file only by
  `application-local.properties` (profile `local`), and `pom.xml` keeps it off the classpath, so tests never load
  it (see Deviations).
- [x] **Fail fast** (`MockOmopDataSourceConfig`) if profile `local` is active or a `dev.properties` source is loaded
  (checked before any bean), `omopDataSource` isn't the OMOP container, or the index root isn't under
  `target/e2e-search-indices`.
- [x] **First tests:** `PageSecurityIT` (protected pages redirect to login when logged out; an admin can open admin
  pages); a context-start test (proves OMOP schema validation); a reflection test that every e2e `*IT` extends
  `AbstractE2eTest` (else it gets a second, broken context). Done as `ContextStartIT`, `PageSecurityIT` (judge,
  admin and person API pages logged out; dashboard, search indexing and user list as admin; Spring Data REST
  `/api/*` is 404) and the unit test `E2eClassesTest`.
- [x] **Re-verify on PostgreSQL** (2026-12-11): `mvn -Pe2e verify` passes.

## Phase 2: Synthetic OMOP data and fixtures

- [ ] **Generator** (`tools/omop-seed/` + README), run offline, never by `mvn` or CI:
  - **Synthea** (pinned, CSV): fixed `-s`, `-cs`, `-r` (reference date) and state; about 10 people, living and
    deceased.
  - **ETL-Synthea** (pinned, `cdmVersion = "5.3"`) into a throwaway Postgres container. Vocabulary from Athena,
    per developer; gitignored.
  - **Export script:** applies the concept rule and writes PostgreSQL `omop/seed-synthea.sql` (committed), with a
    header listing the versions, seeds and reference date.
- [ ] **`omop/seed-scenarios.sql`:** hand-written edge cases, loaded after the Synthea seed, with IDs clear of
  Synthea's.
- [ ] **Seed people.** Phase = when the rows are added. Record the Synthea `person_id`s for P1, P6 and P7.

  | ID | Scenario | Source | Phase | In baseline pool / indexed |
  |---|---|---|---|---|
  | P1 | Typical: several visit types with all related row types | Synthea | 2 (notes 5) | Yes |
  | P2 | Sparse: one visit, few rows, nulls in optional columns | hand | 2 | Yes |
  | P3 | Search markers (below) | hand | 2 (notes 5) | Yes |
  | P4 | HTML and `<script>` strings in `v-html` fields (`VisitList`, `VisitRelatedList`, `NoteList`, `PoolSummary`) | hand | 6 (notes 5) | Yes |
  | P5 | No visits | hand | 2 | Yes |
  | P6 | Has visits, but **in no baseline pool, so never indexed** | Synthea | 2 | **No** |
  | P7 | Volume: hundreds of measurements; long and Unicode notes | Synthea | 2 (notes 5) | Yes |

  **P3 markers.** The index uses the default analyzer and `simpleQueryString`: whole lower-cased tokens, prefixes
  only via `*`. Needs:
  - single-token markers (e.g. `zebrafish`), each in exactly one visit per field: condition, procedure,
    observation, measurement and drug names, provider, care site, `visit_source_value` (note text in Phase 5);
  - a mixed-case marker; a prefix case (`zebra%` → `zebra*`, `PersonController.wildcardQueryValue`);
  - a marker shared with another person, to check results stay within one person;
  - visits with no related rows, and with only one kind, for "With Data".
- [ ] **Data rules** (D7; check in PR review):
  - Synthea output is accepted as-is.
  - **Concepts:** keep real IDs and names only for allowlisted open vocabularies (RxNorm, LOINC, OMOP-defined such
    as Visit, Type, Gender, Race, Ethnicity). Remap the rest (SNOMED, CVX, CPT4, …) to IDs ≥ 2,000,000,000 with
    generated names, rewriting matching `*_source_value`s. Commit only referenced concepts; include any LOINC
    notice required.
  - Hand-written rows use local concepts and obviously fake names ("Test Provider Alpha").
  - Dates are relative to `refreshDate`.
  - No real or de-identified patient data or note text.
- [ ] **`e2e/support/AppFixtures`**, once per context:
  - via the app repositories (like ogenda's `LookupListIT`), create an annotation schema with labels, a topic set,
    topics, and a pool with a pool entry (`PoolEntry.documentId`) per seed person except P6;
  - then build the index ([test setup rules](#hibernate-search-index)).
  - Display configuration comes from Flyway; tests that change it restore it.

## Phase 3: Core tests (in priority order)

Phase 2 data only. With Phase 1's tests, this is the CI suite.

- [ ] **Judging** (`judge.js`, `/judge/pool/{poolId}/topic/{topicId}`): `JudgmentShell` loads an entry;
  `PersonSummary` shows P1's demographics and age from `refreshDate`.
- [ ] **Browsing** (`OmopBrowser`, `VisitList`, `VisitTimeline`, `VisitRelatedList`, `GroupedList`): visits and
  timeline render; a selected visit shows conditions, drugs and measurements (grouped), observations and
  procedures; P2 and P5 show placeholders.
- [ ] **Filtering** (P3): "With Data" shows exactly the visits with related rows; "any" finds a non-note marker
  within one person; the condition filter covers SQL `LIKE`.
- [ ] **Judgments** (`EntryJudgment`, `JudgeEntry`): a saved judgment survives a reload.

## Phase 4: CI and documentation

- [ ] Add a `run-playwright-tests` job to `.github/workflows/test-build.yaml` using
  `OHSU-OCTRI/shared-workflows/.github/workflows/java-playwright.yaml@main`, `java_version: '21'`, no secrets.
- [ ] README e2e section, adapted from ogenda's: running, `e2e.*` settings (`browser`, `headless`, `slow-mo`,
  `output-dir`), traces, data rules. Note that traces and screenshots (`target/playwright-java`, uploaded by CI) are
  safe only because all data is synthetic. First run downloads Chromium (~190 MiB, from `cdn.playwright.dev`;
  version fixed by `playwright.version`); progress is hidden by Failsafe, so document pre-installing it
  (`exec:java` with `com.microsoft.playwright.CLI install chromium`).
- [x] **Security-adjacent configuration:** [E2E-SAFEGUARDS.md](E2E-SAFEGUARDS.md) (2026-12-11), not the README:
  how and why each safeguard works and what breaks it. Keep it current when a safeguard changes; the README e2e
  section links to it.
- [ ] Update `CHANGELOG.md`.

## Phase 5: Synthetic clinical notes (after CI is green)

ETL-Synthea doesn't fill `note`.

- [ ] **`omop/seed-notes.sql`:** invented text on visits of P1, P3, P4 and P7. Cover `NoteList.vue`
  `preview`/`expand`: shorter than, exactly and longer than `previewSize`; very long; Unicode; markup (P4); the P3
  note marker and a mixed-case marker.
- [ ] Re-run Phase 3: notes change "With Data" and "any" results.

## Phase 6: Extended tests (optional)

- [ ] **Phase 2 data:**
  - remaining `LIKE` filters (procedure, observation, measurement, medication); prefix and mixed-case markers;
  - pins (`PinControl`): create, delete; another user's pin refused (`ForbiddenException`);
  - display configuration: hiding a column or enabling a filter changes the tables;
  - administration: `/admin/dashboard` (`AdminDashboard`, `PoolSummary`), `/admin/pool/merge` (`PoolMerge`),
    annotation schema pages (`judge-control.js`, `annotation-admin.js`), judge vs. admin access;
  - search index administration (`/admin/search_indexing`), in **one class**:
    - a job records status and person count; deleting the index empties results; both refused while `STARTED`;
    - a new pool entry for P6 isn't searchable until re-indexing (current behavior);
    - afterwards, delete its pool entries and rebuild the baseline index;
  - P4 markup in non-note fields (adds P4 to `seed-scenarios.sql`): renders as the team decides; no script runs;
  - a small mocked tier: `page.route()` JSON for `/data/api/person/**` to reach error and loading states.
- [ ] **Phase 5 notes:** `NoteList` rendering and preview/expand at each length boundary; the note filter and
  "any" on note text; P4 markup in notes; P7 long and Unicode notes.

## Rules for keeping real data out (apply to every phase)

1. Never point tests at a configured OMOP source or add a mode that does. The `@DynamicPropertySource` overrides and the
   fail-fast guards enforce this; tests never load `dev.properties` (profile `local` only).
2. Never read, purge or write the default `search_indices/` (it may index real notes). Never upload an index from
   CI.
3. No real or de-identified patient data in any committed file, log or fixture; follow the
   [data rules](#phase-2-synthetic-omop-data-and-fixtures).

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
failing.**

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
  keeps the files, so an unreadable old format must be deleted by hand (`UPGRADING.md`); rule 1 avoids this.
- **Runs in the background:** the `SearchIndexJob` later becomes `COMPLETED` or `FAILED`.
- **Batches** of `search-indexing.batch-size` (900), as Oracle allows at most 1,000 `IN` values.
- **Uploading or merging pools doesn't index new people;** an admin re-runs indexing, as in production.

**Test setup rules:**
1. **A new index directory per run** under `target/`: no real-data index, leftovers or Lucene lock conflicts.
2. **Build once per context** in `AppFixtures`, after the baseline pool entries: `Indexer.indexPersistedData` with
   a new `SearchIndexJob`, then poll for `COMPLETED`. Fail on `FAILED` or timeout.
3. **Ordinary tests treat the index as read-only.** They may create pools for seed people but never start or delete
   indexing; only the index administration class does, and it restores the baseline (Phase 6).
4. **Never leave a job `STARTED`** (it blocks starts and deletes). A clean-up step marks leftovers `FAILED`.
5. **Measure indexing time** and note it here; expect seconds.

**Deferred:** testing several batches (e.g. `batch-size=2`) needs a second context. Cover it outside the browser
suite, or decide later and record a deviation.

## PostgreSQL

Resolve during Phases 1–2; record outcomes here or as deviations. (Oracle outcomes, 2026-12-08, before D2
changed: no naming strategy, blank `default-schema`, `float` validated without `OmopTypeContributor`.)

- [ ] **Image:** `postgres:17`, by tag. Still to check: CI. Consider container reuse locally.
- [x] **Identifier case:** unquoted CDM names fold to lower case; the default naming validates (2026-12-11).
- [x] **Schema:** `public`; `omop.hibernate.default-schema` left blank (2026-12-11).
- [x] **Numeric types:** CDM `NUMERIC` columns (`quantity`, `value_as_number`, `range_*`) validate against
  `Float` through `OmopTypeContributor` (2026-12-11).
- [ ] **Seed SQL dialect** (generated and hand-written): standard `DATE`/`TIMESTAMP` literals, multi-row
  `INSERT`s. `schema.sql` runs as the container's single init script; check seed file order.
- [ ] **`note.note_text` `TEXT`:** validates against `length = Integer.MAX_VALUE`? indexes? (Phase 5)
- [ ] **Indexer load:** `MassIndexer` (`idFetchSize(150)`, 4 loader threads) vs. the connection pool.
- [x] **Licence:** PostgreSQL License; no restrictions in CI.

## Findings outside the plan

Not part of this work; may need tickets.

- **OMOP repositories were exposed through Spring Data REST** (2026-12-04; fixed in OA-207, #235): entities under
  `/api/*`, unaudited, writable by any authenticated user. Dependency, annotations and auto-configuration removed;
  `PageSecurityIT` checks `/api/*` returns 404.
- **Stale docs** (2026-12-08): `README.md` gives the old indexing URL `/admin/search/init_index` (now
  `/admin/search_indexing/start`); `src/test/resources/test-application.properties` sets `spring.datasource.url`,
  which the app doesn't read, and nothing loads it.
- **`NoteList` preview/expand disagree at exactly `previewSize`** (2026-12-08): `preview` adds the "…" icon, but
  `expand` adds the collapse icon only when longer.
- **`dev.properties` was packaged into the jar** (2026-12-10; fixed): the classpath import meant a developer's
  `src/main/resources/dev.properties` went into `omop_annotator.jar` and the Docker image. Now excluded from the
  build in `pom.xml` and imported as a file under profile `local`.

## Deviations

| Date | Section | Deviation | Reason |
|---|---|---|---|
| 2026-12-08 | Architecture, Phase 1 | `@OmopAnnotatorE2eTest` split into `@OctriE2eTest` and `@MockOmopDataSource` | Keep the ogenda copy close (D3); isolate app-specific OMOP setup. |
| 2026-12-08 | D5, D7, Phase 2 | Seed from Synthea + ETL-Synthea plus hand-written cases; hybrid concepts; Synthea output accepted as-is | Realistic clinical structure without real data; user decision on rules. |
| 2026-12-08 | Phases 3, 5, 6 | Phase 3 cut to core tests; notes deferred to Phase 5; other tests moved to optional Phase 6 | Smaller first pass on Phase 2 data, validated in CI first. |
| 2026-12-08 | Phases 1, 2 | `omop/schema.sql` moved from Phase 2 to Phase 1 | `ddl-auto=validate` needs the OMOP tables before the app can start; user decision. |
| 2026-12-08 | Architecture, Phase 1 | Container properties via `@DynamicPropertySource` in `AbstractE2eTest` (every `*IT` extends it), static containers, instead of `DynamicPropertyRegistrar` beans and annotation-only classes | Registrars apply after Tomcat has already built both data sources (and the index root); user chose option 3 of [E2E-CONTAINER-PROPERTIES.md](E2E-CONTAINER-PROPERTIES.md). |
| 2026-12-08 | Phase 1, Rules | `dev.properties` hidden by a committed marker-only shadow plus a startup guard, not by blanking `spring.config.import` | A canary showed Boot still processes `application.properties`' own import. User chose the shadow: the overrides and guards already block real OMOP access; the shadow prevents future unset keys, side effects (e.g. mail) and per-developer behavior. Superseded 2026-12-10. |
| 2026-12-10 | Phase 1, Rules | Shadow replaced: `application.properties` imports `file:./dev.properties` only under profile `local`; guard fails if `local` is active or a `dev.properties` source loads | Review: the overrides and guards, not the shadow, block real OMOP access; the shadow only kept other settings out. The profile does that with no committed masking file and also keeps credentials out of the jar. User decision. File location and import changed 2026-12-11. |
| 2026-12-08 | Oracle, Phase 1 | All container images pinned by digest, including Ryuk (it has the Docker socket) | `gvenzl/oracle-free` comes from a personal Docker Hub account; pinning blocks re-pointed tags. User chose this over Oracle's own `container-registry.oracle.com/database/free` (needs a custom container class, slower start), a mirrored registry, or PostgreSQL (reopens D2). Superseded 2026-12-11. |
| 2026-12-11 | Phase 1, Rules | `dev.properties` back at `src/main/resources/`, kept off the classpath by a `pom.xml` resource exclusion; import moved from a `local` profile document in `application.properties` to `application-local.properties` | PR review on developer friction: restores the usual location and removes the fragile `#---` document split. Same behavior; profile `local` and the guards unchanged. |
| 2026-12-11 | D2, Phase 1, PostgreSQL | OMOP test database changed from Oracle Free to PostgreSQL | PR review: Oracle doesn't match production (SQL Server), and the code is meant to be database-agnostic. User chose PostgreSQL over SQL Server: official multi-arch image, fast start, native ETL-Synthea output. |
| 2026-12-11 | Phase 1, Phase 4 | Images by tag; digest pins (including Ryuk's `testcontainers.properties`) and the `e2e.*-image` overrides removed; `PlaywrightExtension.setting` private again | PR review: not worth the maintenance given the other safeguards; official images only. Overrides were for mirrors, not needed. |

## Change log

| Date | Change | Files | PR / commit |
|---|---|---|---|
| 2026-12-04 | Plan written: D1–D6, search index and OMOP write review, Oracle checklist, findings | `PLAYWRIGHT.md`, `CLAUDE.md`, `README.md` | #233, `d854fa1` |
| 2026-12-08 | Clarified automatic indexing and index purge | `PLAYWRIGHT.md` | #233, `ab75905` |
| 2026-12-08 | Revised: annotation split, Synthea seed (D7), notes deferred, tests phased; shortened throughout | `PLAYWRIGHT.md`, `CLAUDE.md` | #233, `3ab7a32`, `70e864a` |
| 2026-12-08 | Phase 1: Playwright 1.64.0, `spring-boot-testcontainers`, Testcontainers 2.0.5 MySQL and Oracle Free; `e2e` profile | `pom.xml` | #233, `d304fbf` |
| 2026-12-08 | Phase 1: copied ogenda's `PlaywrightExtension`, `support/authlib/*`, `@OctriE2eTest`; `TestContainerConfig` with MySQL, Oracle Free and an `app.datasource.*` registrar | `src/test/java/org/octri/omop_annotator/{TestContainerConfig.java,e2e/}` | #233, `d304fbf` |
| 2026-12-08 | Phase 1: `omop/schema.sql` (11 CDM v5.3 tables from OHDSI's Oracle DDL), loaded as the Oracle container's init script; full OHDSI source kept in `omop/` | `src/test/resources/omop/schema.sql`, `omop/OMOPCDM_oracle_5.3_ddl.sql`, `TestContainerConfig.java` | #233, `ba284e8` |
| 2026-12-08 | Phase 1: `@MockOmopDataSource`, `MockOmopDataSourceConfig` (properties, fail-fast guard), `AbstractE2eTest`, `ContextStartIT`; static containers; decision record | `e2e/`, `TestContainerConfig.java`, `E2E-CONTAINER-PROPERTIES.md` | #233, `ba284e8` |
| 2026-12-08 | Phase 1: `dev.properties` shadow and startup guard; Phase 4 security documentation item | `src/test/resources/dev.properties`, `.gitignore`, `MockOmopDataSource.java`, `MockOmopDataSourceConfig.java`, `ContextStartIT.java`, `PLAYWRIGHT.md` | #233, `ba284e8` |
| 2026-12-08 | Container images configurable (`e2e.mysql-image`, `e2e.oracle-image`; `PlaywrightExtension.setting` made public); comments shortened; `CLAUDE.md` brevity rule covers code comments | `TestContainerConfig.java`, `PlaywrightExtension.java`, `e2e/`, `src/test/resources/`, `CLAUDE.md` | #233, `ba284e8` |
| 2026-12-08 | Images pinned by multi-platform digest: Oracle, MySQL, Ryuk | `TestContainerConfig.java`, `src/test/resources/testcontainers.properties`, `PLAYWRIGHT.md` | #233, `ba284e8` |
| 2026-12-08 | Phase 1: `UnauthenticatedAccessIT`, `E2eClassesTest`; Oracle checklist outcomes; Phase 1 done | `e2e/`, `PLAYWRIGHT.md` | #233, `ba284e8` |
| 2026-12-10 | `UnauthenticatedAccessIT` renamed `PageSecurityIT`; admin access test | `e2e/PageSecurityIT.java`, `PLAYWRIGHT.md` | #233, `b1173ca` |
| 2026-12-10 | `dev.properties` shadow replaced by profile `local` import from `file:./`; guard and `ContextStartIT` updated; `ApplicationPropertiesTest` checks the profile document split | `application.properties`, `ApplicationPropertiesTest.java`, `.gitignore`, `src/test/resources/dev.properties` (deleted), `MockOmopDataSourceConfig.java`, `ContextStartIT.java`, `RUNNING.md`, `CHANGELOG.md`, `CLAUDE.md`, `PLAYWRIGHT.md` | #233, `bebc60a` |
| 2026-12-10 | `env.sample` sets `SPRING_PROFILES_ACTIVE=local` for IDE launches that read `.env` | `env.sample`, `RUNNING.md` | #233, `bebc60a` |
| 2026-12-10 | Removed `ContextStartIT.devPropertiesIsNotLoaded`, which can't fail while the guard runs; guard comment | `ContextStartIT.java`, `MockOmopDataSourceConfig.java`, `E2E-CONTAINER-PROPERTIES.md`, `PLAYWRIGHT.md` | #233, `9e5cae0` |
| 2026-12-10 | `E2E-CONTAINER-PROPERTIES.md` restructured (decision and maintainer rules first); bean name and stale "unconfirmed" risk corrected | `E2E-CONTAINER-PROPERTIES.md`, `PLAYWRIGHT.md` | #233, `9e5cae0` |
| 2026-12-10 | Plan and decision record moved to `docs/`; `CLAUDE.md` points to `docs/E2E-CONTAINER-PROPERTIES.md` for container changes | `docs/PLAYWRIGHT.md`, `docs/E2E-CONTAINER-PROPERTIES.md`, `CLAUDE.md`, `README.md`, `AbstractE2eTest.java` | #233, `9e5cae0` |
| 2026-12-11 | OMOP container Oracle Free → PostgreSQL 17 (`schema.sql` from OHDSI's PostgreSQL DDL); images by tag; digest pins, Ryuk pin and image overrides removed | `pom.xml`, `TestContainerConfig.java`, `PlaywrightExtension.java`, `MockOmopDataSourceConfig.java`, `ContextStartIT.java`, `src/test/resources/omop/schema.sql`, `omop/OMOPCDM_postgresql_5.3_ddl.sql` (replaces the Oracle file), `src/test/resources/testcontainers.properties` (deleted), `E2E-CONTAINER-PROPERTIES.md`, `CLAUDE.md`, `PLAYWRIGHT.md` | #233, `aa045aa` |
| 2026-12-11 | `dev.properties` back at `src/main/resources/` (`pom.xml` resource exclusion); import in `application-local.properties`; `DevPropertiesTest` replaces `ApplicationPropertiesTest`; clear error when a required OMOP setting (RUNNING.md) is blank | `pom.xml`, `application.properties`, `application-local.properties`, `OmopDataSourceConfiguration.java`, `DevPropertiesTest.java`, `ApplicationPropertiesTest.java` (deleted), `MockOmopDataSourceConfig.java`, `RUNNING.md`, `CHANGELOG.md`, `env.sample`, `CLAUDE.md`, `PLAYWRIGHT.md` | #237, `dc0778a` |
| 2026-12-11 | Required OMOP settings (URL, driver, username, password) checked at startup; dialect stays optional; Compose passes `OMOP_HIBERNATE_DIALECT` and `OMOP_HIBERNATE_DEFAULTSCHEMA`; local-run docs (what reads `.env` and `dev.properties`); safeguards page (Phase 4 item) | `OmopDataSourceConfiguration.java`, `docker-compose.yml`, `RUNNING.md`, `README.md`, `CHANGELOG.md`, `CLAUDE.md`, `docs/E2E-SAFEGUARDS.md`, `PLAYWRIGHT.md` | #237, `dc0778a` |
| 2026-12-14 | Merged `main` (OA-207 removed Spring Data REST): Findings item fixed; `PageSecurityIT.springDataRestIsOff` regression test; safeguard rewritten | `PageSecurityIT.java`, `docs/E2E-SAFEGUARDS.md`, `PLAYWRIGHT.md` | #233, `4db288d` |
| 2026-12-14 | Phase 1 wrap-up: Status, PostgreSQL checklist outcomes recorded | `PLAYWRIGHT.md` | #233 |
