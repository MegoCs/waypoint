# Work log

The decisions that shaped Waypoint, and why they were made. Each decision has an ID; every commit
that carries a decision out ends with a `Decision: D<n>` trailer, so
`git log --grep="Decision: D4" --oneline` lists the code behind it.

**How this was built, stated plainly.** This entry was built outside the hackathon timeline, on
14 Dec 2026, in one continuous coding-agent session rather than over five days. The developer's
instruction was to take the brief over end to end at production standard; the agent read the brief
and starter kit, proposed and made the decisions below, and wrote the code. "When" therefore gives
the order within that session instead of a day number, and "Agent's role" says honestly who decided
what.

## About your build

| | |
|---|---|
| Stack you built in | Java 25, Spring Boot 4.2 (home stack: C# / .NET, distance: close) |
| Interface (API, CLI, UI, other) | REST API (OpenAPI at `/docs`) and a web UI served by the same service |
| Coding agent(s) and model(s) | Claude Code (desktop app), Claude Fable 5.2 |
| LLM used in the agent feature | Claude Opus 5.5 (`claude-opus-5-5`) through the official Anthropic Java SDK; the model is configurable |
| Extensions built, if any | See "Extensions" at the end of this file |

## Decisions

### D1. Java 25 with Spring Boot 4.2, not Kotlin

- **When:** session start, before any code
- **Area:** architecture
- **Context:** the assigned "close" tier offers Java or Kotlin. Entries are scored on how idiomatic
  the code is in the chosen stack, so the choice decides what "idiomatic" will be judged against.
- **Options considered:** Kotlin with Ktor; Kotlin with Spring Boot; Java 25 with Spring Boot.
- **Choice:** Java 25 (current LTS) with Spring Boot 4.2, built with Maven.
- **Why:** modern Java covers what this domain needs without a second language's idioms to get
  wrong: records for values, sealed interfaces with pattern-matching `switch` for outcomes such as
  "the agent answered / the agent was unavailable", and virtual threads for blocking LLM calls.
  Spring Boot is the stack's mainstream service framework, so a reviewer can judge the code against
  well-known conventions. Trade-off: more ceremony than Kotlin, and Boot 4.2 is recent, so a few
  APIs (Jackson 3, modular starters) had to be checked against the compiler rather than memory.
- **Agent's role:** the agent made this choice from the dashboard's stack list and the scoring
  rules; the developer had only asked for a production-grade result. The project skeleton came from
  Spring Initializr (a public generator), then the agent rewrote the build file.
- **Commits:** see `git log --grep="Decision: D1"`
- **Looking back:** filled in at the end of the session.

### D2. One service that serves both a REST API and a no-build web UI

- **When:** session start
- **Area:** interface
- **Context:** any interface is allowed, but all five capabilities must be shown working on screen
  in a three-minute video, and the judged code is the Java.
- **Options considered:** API only, demonstrated with curl or Swagger; server-rendered pages
  (Thymeleaf + htmx) next to the API; a separate React front end; a static HTML/ES-module UI served
  by the service and talking only to the public API.
- **Choice:** a versioned REST API (`/api/v1`) with OpenAPI docs, plus a static UI in
  `src/main/resources/static` that uses nothing but that API.
- **Why:** the UI makes the demo legible, and because it is only an API client there is one
  backend surface to test, not two. No Node toolchain means `./mvnw spring-boot:run` is still the
  whole build. Trade-off: hand-written JavaScript without a framework, kept deliberately small.
- **Agent's role:** agent's proposal and decision. Server-rendered pages were rejected because they
  would have duplicated every use case in a second set of controllers.
- **Commits:** see `git log --grep="Decision: D2"`
- **Looking back:** filled in at the end of the session.

### D3. PostgreSQL with Flyway and hand-written SQL through `JdbcClient`

- **When:** session start
- **Area:** data
- **Context:** profiles, goals, paths and their history must survive restarts and concurrent edits.
- **Options considered:** in-memory or H2 storage; JPA/Hibernate; Spring Data JDBC aggregates;
  `JdbcClient` with explicit SQL.
- **Choice:** PostgreSQL 18, schema owned by Flyway migrations, repositories written with
  `JdbcClient`, optimistic locking with a `version` column.
- **Why:** the model is small (five tables) and the interesting behaviour is in the planner, not in
  object-relational mapping. Explicit SQL keeps every query visible and avoids surprises such as
  delete-and-reinsert of child rows, which would have discarded step ids on every save. Check
  constraints repeat the domain's invariants in the database. Tests run against the real database
  with Testcontainers. Trade-off: more repository code than a derived-query framework, and Docker is
  needed to run the service and its integration tests.
- **Agent's role:** agent's decision. It first leaned towards Spring Data JDBC and dropped it
  because path steps need stable ids across replans.
- **Commits:** see `git log --grep="Decision: D3"`
- **Looking back:** filled in at the end of the session.

## Extensions

Filled in as they are built.

## Anything else

Filled in at the end of the session: known limitations and what would come next.
