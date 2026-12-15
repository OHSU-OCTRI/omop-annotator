# OA-205 archive: real-data safeguards (abandoned)

Not required reading. A record of work on branch `oa-205-playwright-setup` (PRs #233, #237), 2026-12-08 to
2026-12-14, so it isn't repeated. The current plan is [PLAYWRIGHT.md](../../PLAYWRIGHT.md).

## Why it was abandoned

The e2e work assumed developer machines hold real OMOP credentials (`.env`, `dev.properties`) and an index of real
note text (`search_indices/`), so most of the effort went into keeping that data out of tests, the jar and Claude's
context. Each safeguard added configuration and developer friction. The team chose instead to remove the risk at its
source: local development uses synthetic data only (PLAYWRIGHT.md, M1, Phase 1). Work restarted from `70e864a` on
`oa-205-new-plan`; lessons still relevant were moved into the plan.

## Approaches tried

| Approach | Why tried | Why dropped | Commits |
|---|---|---|---|
| Blank `spring.config.import` in tests to skip `dev.properties` | Tests must not load real credentials | A canary showed Boot still processes `application.properties`' own import | `ba284e8` |
| Committed marker-only `src/test/resources/dev.properties` shadow, plus a startup guard | Hide the developer's file on the test classpath | Overrides and guards, not the shadow, blocked OMOP access; a masking file confuses developers | `ba284e8` |
| Import `file:./dev.properties` only under profile `local` (a `#---` document in `application.properties`, later `application-local.properties`); `pom.xml` excludes it from resources; `env.sample` sets `SPRING_PROFILES_ACTIVE=local`; `RUNNING.md` table of what each run mode reads | Keep credentials out of tests and the jar | Fragile and confusing (three run modes read different files); unnecessary once local data is synthetic | `bebc60a`, `dc0778a` |
| Startup guards (`MockOmopDataSourceConfig`): fail if profile `local` is active, a `dev.properties` source loads, `omopDataSource` isn't the container, or the index root isn't under `target/e2e-search-indices` | Fail before Hibernate connects to a real source or opens `search_indices/` | Guard real data that no longer exists locally | `ba284e8`, `bebc60a` |
| Clear startup error naming a blank OMOP URL, driver, username or password | Misconfigured local runs failed with obscure driver errors | Part of the local-config rework; can return as a small change if wanted | `dc0778a` |
| Images pinned by digest (Oracle, MySQL, Ryuk via `testcontainers.properties`), with `e2e.*-image` overrides | `gvenzl/oracle-free` came from a personal Docker Hub account | Maintenance cost; moot with official images | `ba284e8`, `aa045aa` |
| Oracle Free OMOP container (D2) | Assumed to match production | Production is SQL Server; replaced by PostgreSQL (kept in the plan). Oracle outcomes: no naming strategy, blank `default-schema`, `float` validated without `OmopTypeContributor` | `ba284e8`, `aa045aa` |
| `AbstractE2eTest` base class with `@DynamicPropertySource` and static containers; `E2eClassesTest` checks every `*IT` extends it | Container settings must exist before the context refreshes (plan, O1). Alternatives: a custom `ContextCustomizer` (keeps annotations, ~40 lines), `dependsOn` from property beans (rejected: a missed bean fails silently) | Not wrong, but chosen while guards drove the design; reopened as O1 | `ba284e8` |
| `docs/E2E-SAFEGUARDS.md`, `docs/E2E-CONTAINER-PROPERTIES.md` | Explain each safeguard and the property-timing decision | Their subjects were dropped; timing facts moved into the plan | `9e5cae0`, `dc0778a` |

Phase 1 infrastructure (Playwright 1.64.0, ogenda's `PlaywrightExtension` and `support/authlib/*`, `@OctriE2eTest`,
MySQL 8.4 and PostgreSQL 17 containers, `omop/schema.sql`, `ContextStartIT`, `PageSecurityIT`) passed
`mvn -Pe2e verify` on 2026-12-11 and can be reused from `aa045aa`/`4db288d`.
