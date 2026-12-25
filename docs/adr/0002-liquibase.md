# 0002. Liquibase owns the schema

Status: Accepted (2026-12-25)

## Context
Backend, training scripts and tests all depend on the same schema. Hibernate auto-DDL and hand-run SQL drift apart.

## Decision
Every schema change, including roles, grants and views, is a Liquibase changeset run by backend at startup through
`spring-boot-starter-liquibase`. Hibernate only validates.

## Consequences
- The schema is versioned, reviewable and the same in tests and in the demo.
- Applied changesets are never edited. A fix is a new changeset.
- In Spring Boot 4, adding only `liquibase-core` compiles but runs no migrations. A test must assert that a table exists.
- Spring Boot 4.2.1 manages Liquibase 5.0.5, which is under the Functional Source License (FSL-1.1-ALv2), not Apache 2.0.
  Check the terms before any commercial use. Flyway is the alternative that Boot also manages.
