# Waypoint: instructions for coding agents

Waypoint is a hackathon entry for "Go beyond your stack": a service that turns a developer's skills
and a goal into a learning path. The brief is in `docs/challenge/README.md`; the HTTP contract is in
`docs/api-contract.md`. Entries are judged on how idiomatic the Java is and on how well the agent
feature behaves, including when an LLM call fails. Write code a senior Java reviewer would accept.

## Stack

Java 25, Spring Boot 4.2 (Spring Framework 7, Jackson 3 in `tools.jackson.*`), Maven, PostgreSQL 18
with Flyway, `JdbcClient` with explicit SQL, the official Anthropic Java SDK, Resilience4j circuit
breaker, JUnit 5 + AssertJ + Testcontainers. The web UI is static files in
`src/main/resources/static` with no build step.

## Commands

Set `JAVA_HOME` to a JDK 25 first. On this machine:
`export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-25.0.5.10002-hotspot"` (Git Bash).

- `./mvnw -B -ntp -q spotless:apply`: format; run before every commit
- `./mvnw -B -ntp test`: all tests; needs Docker running for Testcontainers
- `./mvnw -B -ntp test -Dtest=PathPlannerTest`: one test class
- `./mvnw -B -ntp verify`: tests, formatting check and coverage report
- `./mvnw spring-boot:run`: run locally; starts PostgreSQL from `compose.yaml`

## Layout

Packages are by feature under `io.github.megocs.waypoint`, and dependencies point one way:
`skill` ← `goal` ← `learner` ← `gap` ← `path` ← `agent`. A package never imports from one to its
right. `learner` tells `path` about changes with the `LearnerChanged` event instead of calling it.

- `skill`: the skill graph (reference data from `data/skills.json`) and `Proficiency`
- `goal`: goals, requirements, templates, the foundation rule, the rule-based interpreter
- `learner`: the `Learner` aggregate, its repository and `LearnerService`
- `gap`: gap analysis and effort estimates
- `path`: `LearningPath` aggregate, `PathPlanner`, progress, `PathService`
- `agent`: everything that touches the LLM

## Conventions

- Records for values, final classes with behaviour for aggregates, sealed interfaces plus
  pattern-matching `switch` for outcomes. No Lombok.
- Constructor injection only; package-private by default; `public` only for what another package
  uses.
- Packages are `@NullMarked`; mark the exceptions with JSpecify `@Nullable`. Return `Optional` from
  lookups, never pass it as a parameter.
- Domain objects validate themselves in constructors and throw `IllegalArgumentException`. Request
  DTOs carry Bean Validation annotations so bad input is rejected with field errors first.
- SQL lives in text blocks in `Jdbc*Repository` classes. Schema changes are new Flyway migrations.
- Services own transactions through `TransactionOperations`. Never call the LLM inside one.
- The LLM proposes, the service decides: every LLM output is validated against the skill graph and
  the learner's profile before it is stored, and every LLM call goes through `AgentGateway`, which
  returns `AgentResult` (answered or unavailable) and never throws. Each agent feature must have a
  deterministic fallback and must tell the learner when the fallback was used.
- Errors leave the API as RFC 9457 problem details.
- Javadoc says why a class exists and what is not obvious; no comments that restate code.
- Tests: plain JUnit + AssertJ for domain logic, no Spring context unless the test is about wiring,
  SQL or HTTP. Integration tests import `TestcontainersConfiguration`. Test names describe behaviour
  (`replanKeepsFinishedSteps`). Never call the real LLM in tests; fake `LlmClient`.

## Git and the work log

- Commit small, logical steps. Never amend, squash, rebase or force-push: the hackathon reviews the
  raw history.
- A commit that carries out a decision from `.worklog/README.md` ends with a trailer line
  `Decision: D<n>` (one line per decision), followed by the co-author trailer.
- Log a new decision in `.worklog/README.md` in the same commit as the first code that carries it
  out, or earlier. Only decisions with real alternatives belong there.
- Never commit secrets: no API keys, tokens or `.env` files. Credentials for Claude come from the
  environment at runtime.
