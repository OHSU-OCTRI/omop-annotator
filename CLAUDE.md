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
- `application.properties` imports `optional:dev.properties`, which may hold real OMOP credentials.
- **Search:** Hibernate Search (Lucene) indexes OMOP visits. Only the admin indexing job fills the index; when it's
  empty, the "With Data", note and "any" filters return nothing, without an error.
- **Commands:**
  - `mvn package` builds the app (webpack runs as part of it);
  - `npm test` runs the Karma/Jasmine component tests;
  - `docker compose up` runs the app locally (see `README.md` and `RUNNING.md`).

## Sensitive data rules

- Never read, print, copy or commit real OMOP data. That includes `.env`, `dev.properties`, `search_indices/` (it
  may hold an index of real note text) and `docker_data/`.
- Test data is always synthetic and follows the rules in `PLAYWRIGHT.md`.
- Local development is moving to synthetic data only (`PLAYWRIGHT.md`, Phase 1); revise these rules when it lands.

## Writing documentation and comments

Applies to markdown and to code comments (Javadoc, block and inline). Keep them as brief as possible; comments say
what the code can't, not what it does. After writing, re-read and ask:

1. Is any of it interesting but not important? Consider removing it.
2. Can it be shorter, by dropping filler words or using terser grammar? Do so unless an experienced developer
   would find the result confusing.

## Plans and motivations

Applies to `PLAYWRIGHT.md` and any other plan or proposal.

- **Motivations first.** State the motivating concerns and goals before phases, and phases before steps. Decisions,
  phases and Deviations rows cite the motivations they serve. Each phase opens with a one-line purpose ending in its
  citations, e.g. "Make synthetic data the local default (serves M1, M5)", so readers needn't look them up.
- **Don't settle what isn't settled.** Keep unresolved choices as open decisions with their motivations and options;
  don't write a past implementation in as if it were decided. Keep later phases brief where an earlier phase or an
  open decision could change them.
- **Check alignment.** Check every plan, proposal or deviation against the motivations. If one doesn't align, stop,
  ask for guidance, and ask whether the motivation itself should change.
- **Look for drift.** When reading a plan, and before starting a phase, re-read its motivations and look for
  conflicts with the plan. Developers edit either by hand; report any inconsistency before acting.

## Playwright e2e work: `PLAYWRIGHT.md`

`PLAYWRIGHT.md` is the plan and the record for adding Playwright for Java e2e tests. **Read it before any e2e,
test infrastructure, OMOP seed data or search index work.**

- **Follow it.** Its decisions were made with the user and cite its motivations; reopen one only when asked
  or when a motivation changes. Resolve its open decisions with the user. Its rules for keeping real data
  out apply to every change.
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
  removed sections (Status, Motivations, Open decisions, Deviations, Change log), a different way of recording
  changes, or the plan moving to another file.
- **Reference implementation:** `../ogenda` (its `e2e` test package, `e2e` Maven profile and README section).
  Check there before inventing new patterns.
