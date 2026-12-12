# CLAUDE.md

## Project

OMOP Annotator: a Spring Boot 4 / Java 21 app with Mustache pages and Vue 3 components
(`src/main/resources/frontend`).

- **Two data sources:**
  - a writable MySQL app database (`app.datasource.*`, `ApplicationDataSourceConfiguration`; Flyway);
  - a **read-only external OMOP database** (`omop.datasource.*`, `OmopDataSourceConfiguration`) that holds
    **sensitive patient data**.
  - Neither uses `spring.datasource.*`, so `@ServiceConnection` and Boot's datasource auto-configuration don't
    apply.
- Under profile `local` only, `application-local.properties` imports `src/main/resources/dev.properties` as a file
  (`pom.xml` keeps it off the classpath); it may hold real OMOP credentials. Tests must never activate `local`.
- **Search:** Hibernate Search (Lucene) indexes OMOP visits. Only the admin indexing job fills the index; when it's
  empty, the "With Data", note and "any" filters return nothing, without an error.
- **Commands:**
  - `mvn package` builds the app (webpack runs as part of it);
  - `npm test` runs the Karma/Jasmine component tests;
  - `docker compose up` runs the app locally (see `README.md` and `RUNNING.md`).

## Sensitive data rules

- Never read, print, copy or commit real OMOP data. That includes `.env`, `dev.properties`, `search_indices/` (it
  may hold an index of real note text) and `docker_data/`.
- Test data is always synthetic and follows the rules in `docs/PLAYWRIGHT.md`.

## Writing documentation and comments

Applies to markdown and to code comments (Javadoc, block and inline). Keep them as brief as possible; comments say
what the code can't, not what it does. After writing, re-read and ask:

1. Is any of it interesting but not important? Consider removing it.
2. Can it be shorter, by dropping filler words or using terser grammar? Do so unless an experienced developer
   would find the result confusing.

## Playwright e2e work: `docs/PLAYWRIGHT.md`

`docs/PLAYWRIGHT.md` is the plan and the record for adding Playwright for Java e2e tests. **Read it before any e2e,
test infrastructure, OMOP seed data or search index work.**

- **Follow it.** Its decisions (D1–D6) were made with the user; don't reopen them without being asked. Its rules
  for keeping real data out apply to every change.
- **Testcontainers: `docs/E2E-CONTAINER-PROPERTIES.md`.** Read it before changing the containers,
  `AbstractE2eTest` or the properties it sets, or anything the app reads while building its data sources or index.
  Keep it accurate in the same change.
- **Safeguards: `docs/E2E-SAFEGUARDS.md`** explains each real-data safeguard to developers. Update it in the same
  change when one is added, changed or removed.
- **Keep it current in the same change as the code:**
  - tick checklist items and update the **Status** line when a phase finishes;
  - for any departure from the plan, add a row to **Deviations** with the reason, and fix the affected plan text
    so the document stays consistent (the plan describes what we intend now; Deviations explains how it changed);
  - add a row to **Change log** for each repository change (files, plus PR or commit if known);
  - record outcomes of open items (the PostgreSQL checklist, indexing time) in place;
  - add new code-review discoveries that aren't in scope to **Findings outside the plan**.
- **Ask before deviating** when a change would alter a decision, the data rules, or the single shared Spring
  context design.
- **Keep it concise.** It is read as context in future sessions: prefer editing existing text to appending
  narrative.
- **Keep the README in step.** The "End-to-end testing plan" section of `README.md` tells developers how to edit
  `PLAYWRIGHT.md` safely. Update it in the same change if those editing rules change, for example renamed or
  removed sections (Status, Deviations, Change log), a different way of recording changes, or the plan moving
  to another file.
- **Reference implementation:** `../ogenda` (its `e2e` test package, `e2e` Maven profile and README section).
  Check there before inventing new patterns.
