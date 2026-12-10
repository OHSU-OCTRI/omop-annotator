# E2E container properties: why `@DynamicPropertySource`

Decision record for the e2e tests ([PLAYWRIGHT.md](PLAYWRIGHT.md)), 2026-12-08.

## Problem

The app builds its data sources from `app.datasource.*` and `omop.datasource.*`, not `spring.datasource.*`, so
Boot's `@ServiceConnection` can't supply the Testcontainers' details. The plan used `DynamicPropertyRegistrar`
beans instead, but they apply only when Spring creates ordinary singletons. Before that, during refresh, the
embedded Tomcat starts: Spring Security → authlib's `UserRepository` → JPA mapping context →
`omopEntityManagerFactory` → `omopDataSource`. The data sources were built from `application.properties`' blank
values, and startup failed with an empty driver class.

The same early path reads `search.backend-directory-root` (merged into the OMOP entity manager by `SearchConfig`),
`omop.hibernate.dialect` and `omop.data.refreshDate`. Had the driver not failed first, Hibernate Search would have
opened the default `search_indices/`, which may index real notes.

**Any fix must set every container property before the context starts.**

## Options

Both 1 and 3 do: `@DynamicPropertySource` is itself a `ContextCustomizer`. Their properties go first, ahead of
`application.properties` and `dev.properties`, and the app still reads them through its own configuration classes.
The fail-fast guard still checks the real `omopDataSource` bean, and now the search index root too.

| | 1. Own `ContextCustomizer` | 2. `dependsOn` to registrars | 3. `@DynamicPropertySource` base class (**chosen**) |
|---|---|---|---|
| How | Factory in `spring.factories` reacts to `@OctriE2eTest` / `@MockOmopDataSource` | Make the app's property beans depend on the registrar beans | Static method in `AbstractE2eTest`, which every `*IT` extends |
| Timing | Before refresh | Uncertain: works only if registrars apply on creation | Before refresh |
| Covers every early reader | Yes | Only beans listed by name (`applicationDataSourceProperties`, `omopDataSourceProperties`, `omopHibernateProperties`, `searchConfig`, `omopDataConfig`) | Yes |
| Failure if incomplete | — | **Silent** for the index path: falls back to `search_indices/` | A class that doesn't extend the base has blank data source properties; most likely startup fails (unconfirmed) |
| Design | Keeps annotation-only design; closer to ogenda | Keeps plan and ogenda | Inheritance replaces annotation-only design |
| Cost | ~40 lines of custom wiring; `equals`/`hashCode` needed for context caching | Small, but depends on main-code bean names | Standard Spring/Testcontainers pattern; least custom code |

**Shared caveat (1 and 3):** containers are static singletons for the JVM (Ryuk removes them at exit). A second
context would share them rather than get fresh ones; the reflection test (every `*IT` extends `AbstractE2eTest`)
prevents second contexts.

## Choice

Option 3: standard, least custom code, and the base class gives every test the one shared context by construction.
Option 2 was rejected because an incomplete list fails silently against the data rules.
