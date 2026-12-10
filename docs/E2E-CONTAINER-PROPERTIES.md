# E2E container properties: why `@DynamicPropertySource`

Decision record for the e2e tests ([PLAYWRIGHT.md](PLAYWRIGHT.md)), 2026-12-08.

## Decision

`AbstractE2eTest` sets every container property (`app.datasource.*`, `omop.*`, `search.backend-directory-root`)
in a static `@DynamicPropertySource` method, and every e2e `*IT` extends it. These properties override all other
sources and apply before the context starts.

**When changing e2e setup:**

- Any new setting that the OMOP data source, entity manager or index reads must be added to `AbstractE2eTest`.
  Otherwise it falls back to `application.properties` or the environment.
- Don't move the properties to `DynamicPropertyRegistrar` beans or `@ServiceConnection`. They apply too late
  (see below).
- Every `*IT` must extend `AbstractE2eTest`; `E2eClassesTest` enforces it. A class that doesn't gets a second
  context with neither the container properties nor the guards.

## Why

The app builds its data sources from `app.datasource.*` and `omop.datasource.*`, so `@ServiceConnection`, which
fills only `spring.datasource.*`, can't supply them.

`DynamicPropertyRegistrar` beans apply when Spring creates ordinary singletons. By then, the embedded Tomcat has
already started, and on its way it builds the OMOP side:

Spring Security → authlib's `UserRepository` → JPA mapping context → `omopEntityManagerFactory` → `omopDataSource`

The data sources were built from `application.properties`' blank values, so startup failed with an empty driver
class. The same path also reads `omop.hibernate.dialect`, `omop.data.refreshDate` and
`search.backend-directory-root` (through `SearchConfig`). If the driver hadn't failed first, Hibernate Search
would have opened the default `search_indices/`, which may index real notes.

So every container property must be set before the context starts.

## Options considered

1. **Own `ContextCustomizer`**, registered in `spring.factories`, reacting to `@OctriE2eTest` or
   `@MockOmopDataSource`. Applies before refresh, and keeps ogenda's annotation-only design. About 40 lines of
   custom wiring, plus `equals`/`hashCode` for context caching.
2. **`dependsOn` from the app's property beans to the registrars.** Covers only the beans listed by name
   (`applicationDataSourceProperties`, `omopDataSourceProperties`, `omopHibernateProperties`, `searchConfig`,
   `omopDataConfiguration`), and depends on main-code bean names. A missed bean fails silently: the index falls back
   to `search_indices/`. Rejected for that reason.
3. **`@DynamicPropertySource` in a base class (chosen).** Applies before refresh; it's a `ContextCustomizer`
   itself. It's the standard Spring/Testcontainers pattern and needs the least custom code, and the base class gives
   every test the one shared context. The cost is that inheritance replaces the annotation-only design.

With 1 or 3, the containers are static and shared by the whole JVM (Ryuk removes them at exit), so a second context
would reuse them. `E2eClassesTest` prevents second contexts.

The guards in `MockOmopDataSourceConfig` check the result: `omopDataSource` must be the Oracle container, and the
index root must be under `target/e2e-search-indices`.
