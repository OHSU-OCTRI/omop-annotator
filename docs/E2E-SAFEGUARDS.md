# E2E test safeguards

The e2e tests run on developer machines that may also hold real OMOP credentials (`.env`, `dev.properties`) and an
index of real note text (`search_indices/`). These safeguards keep tests on synthetic data only. Each lists why it
exists and what would break it. Plan and history: [PLAYWRIGHT.md](PLAYWRIGHT.md).

## `dev.properties` only under profile `local`

`src/main/resources/dev.properties` may hold real credentials. `application-local.properties` imports it as a file,
and only under profile `local`. `pom.xml` leaves it out of the build, so it never reaches `target/classes`, the jar
or tests. (It used to be packaged into the jar and Docker image.)

Don't:
- move the import into `application.properties`;
- remove the `dev.properties` exclusion from `pom.xml`'s `<resources>`;
- activate `local` in tests, or run them from a shell that exports `SPRING_PROFILES_ACTIVE=local`.

Checked by `DevPropertiesTest` (first two) and `MockOmopDataSourceConfig.devPropertiesGuard` (fails the run if
`local` is active or any `dev.properties` source loads).

## Container settings in `AbstractE2eTest`

`AbstractE2eTest` points `app.datasource.*`, `omop.*` and `search.backend-directory-root` at the test containers
and a per-run directory, in a `@DynamicPropertySource` method. These override everything else, including
environment variables, and apply before the app builds its data sources.

- **Every e2e `*IT` extends `AbstractE2eTest`.** A class that doesn't gets a second Spring context without these
  settings or the guards. `E2eClassesTest` fails if one doesn't.
- **A new setting that the OMOP data source, entity manager or index reads must be added there.** Otherwise it
  falls back to a developer's configuration.
- **Keep them in `@DynamicPropertySource`.** `DynamicPropertyRegistrar` beans and `@ServiceConnection` apply too
  late. See [E2E-CONTAINER-PROPERTIES.md](E2E-CONTAINER-PROPERTIES.md).

## Startup guards

`MockOmopDataSourceConfig.omopDataSourceGuard` stops the run before Hibernate connects or opens the index if:
- `omopDataSource` isn't the PostgreSQL test container, or
- the index root isn't under `target/e2e-search-indices`.

Don't weaken them to make a test pass; fix the configuration instead.

## A new index directory per run

The default `search_indices/` may index real notes. Each run uses `target/e2e-search-indices/<random id>`, which
also avoids leftovers and Lucene lock conflicts. Tests must never read, purge or write `search_indices/`.

## Synthetic data only

Test OMOP data is a committed synthetic seed (see the data rules in [PLAYWRIGHT.md](PLAYWRIGHT.md)). Traces and
screenshots (`target/playwright-java`) are uploaded by CI, which is safe only because of this. Never add real or
de-identified patient data to any fixture, log or committed file.

## Spring Data REST stays off

Removed in OA-207. It served OMOP entities under `/api/*`, skipping `DataRequestAuditingAspect`, and accepted
writes, which would also change the index.

Don't:
- re-add `spring-boot-starter-data-rest` or `@RepositoryRestResource`;
- set `spring.autoconfigure.exclude` elsewhere without `DataRestAutoConfiguration`: it replaces the list in
  `application.properties`.

Checked by `PageSecurityIT.springDataRestIsOff` (`/api/person` and `/api/note` return 404).

## Container images

Official images by tag (`mysql:8.4`, `postgres:17`); not pinned by digest. Pinning was dropped after review: the
other safeguards keep real data out regardless of the image.
