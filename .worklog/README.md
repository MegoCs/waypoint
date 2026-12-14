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
| Coding agent(s) and model(s) | Claude Code (desktop app): Claude Fable 5.2 as lead, Claude Opus 5.5 sub-agents for parallel work (see D8) |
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

### D4. The graph's parent link means "builds on", and it works in both directions

- **When:** while modelling the domain, before the planner
- **Area:** data
- **Context:** `skills.json` only gives `parent_id`. The gap analysis must "start from the skill
  graph", so the meaning given to that one link decides how much the graph contributes.
- **Options considered:** treat the graph as a flat catalogue of names; treat a parent as a hard
  prerequisite at the same level as the child; treat a parent as a foundation needed one level
  below the child, and let knowledge of a child imply the foundation.
- **Choice:** the third. Requiring a skill adds its ancestors as `PREREQUISITE` requirements (one
  level lower, at most intermediate), and stating a skill implies a beginner or intermediate level
  of its ancestors (`SkillLevels`). Sibling skills shorten each other's early steps.
- **Why:** it is what makes the service skip what the learner already knows: a Spring Boot
  developer is not sent to learn beginner Java. The graph is imperfect (Kotlin sits under Android),
  so prerequisites are ordinary requirements the learner can remove, and every inferred level is
  shown as inferred. Trade-off: an inferred level cannot be lowered by the learner.
- **Agent's role:** agent's design. It first planned to expand prerequisites inside the gap
  calculation and changed to storing them as visible, removable requirements, because the brief
  says skills "can be added or removed".
- **Commits:** see `git log --grep="Decision: D4"`
- **Looking back:** filled in at the end of the session.

### D5. Planning is deterministic, and a path is replanned in place with a recorded history

- **When:** while designing the path
- **Area:** architecture
- **Context:** the progress check must tell "what happens if the path changes". Paths change when
  the profile, the goal or the requirements change, and when a step is finished.
- **Options considered:** regenerate a new path on every change and discard the old one; keep a
  full snapshot per revision; keep one path, reconcile it with a fresh plan and append what changed
  to a history table.
- **Choice:** one path per learner. `PathPlanner` is a pure function from profile and requirements
  to ordered steps (one step per skill level, ordered by a topological sort with a fixed
  tie-break). `LearningPath.replan` reconciles: finished steps stay, wanted pending steps keep their
  id and tailoring, and each addition or removal is written to `path_change` with its reason.
  Profile changes trigger the replan through a `LearnerChanged` event in the same transaction.
- **Why:** the learner can always see why their path looks different, progress is never lost, and
  the same input always gives the same plan, which keeps the LLM out of the critical path and makes
  the planner testable without one. Trade-off: no way to view an old revision in full, only the
  changes between revisions.
- **Agent's role:** agent's design. It also decided that finishing a step raises the level in the
  learner's profile, so progress and profile cannot drift apart.
- **Commits:** see `git log --grep="Decision: D5"`
- **Looking back:** filled in at the end of the session.

### D6. The LLM proposes, the service decides

- **When:** before writing any LLM code
- **Area:** agent feature
- **Context:** the agent feature is scored on how well it works "including when an LLM call
  fails", and an LLM can also succeed with a wrong answer: an invented skill, an absurd estimate.
- **Options considered:** let the LLM write the whole path as free text; a tool-calling agent loop
  that edits profile and path itself; structured-output calls whose results are validated and
  applied by ordinary code, each with a deterministic fallback.
- **Choice:** two structured-output features. The goal interpreter maps a free-text goal to
  skills of the graph with target levels and reasons; the step coach tailors steps to the learner
  and proposes a time saving from knowledge the graph cannot express (C# shortening Java). Proposals
  are validated before anything is stored: unknown skill ids are dropped, a time saving must name
  skills the learner really has and is clamped to 50 percent, unusable text is rejected per step.
  When there is no usable answer, the rule-based interpreter or the standard guidance is used and
  the response carries a notice saying so; every stored item records whether it came from `AGENT`
  or `RULES`.
- **Why:** the LLM does real work that rules cannot do, but it cannot corrupt state, and its
  absence degrades the experience instead of breaking it. Trade-off: less "agentic" than a tool
  loop; the model cannot ask follow-up questions.
- **Agent's role:** agent's design, following the Claude API guidance bundled with the coding
  agent (structured outputs, Claude Opus 5.5 as default model, server-side refusal fallbacks).
- **Commits:** see `git log --grep="Decision: D6"`
- **Looking back:** filled in at the end of the session.

### D7. One gateway for every LLM call, and never inside a database transaction

- **When:** together with D6
- **Area:** architecture
- **Context:** an LLM call takes seconds, can hang, and can fail for many unrelated reasons.
- **Options considered:** try/catch around each call site; Spring's declarative retry and
  resilience annotations on the client; a single gateway that returns a sealed result type.
- **Choice:** `AgentGateway.ask` returns `AgentResult`, either `Answered` or `Unavailable`, and
  never throws. It applies a caller deadline on a virtual thread, a Resilience4j circuit breaker
  that only counts real outages (not refusals or bad requests), metrics per operation and outcome,
  and optional fault injection for demos. Services commit their deterministic work first and call
  the gateway between transactions.
- **Why:** a sealed result forces every caller to write the failure branch, the compiler checks
  it, and resilience is implemented once. Keeping the call out of transactions means a slow LLM
  never holds a database connection or a row lock. Trade-off: tailoring is applied in a second
  transaction, so the path may have changed in between; advice is therefore matched to steps by
  key and ignored for steps that no longer exist.
- **Agent's role:** agent's design.
- **Commits:** see `git log --grep="Decision: D7"`
- **Looking back:** filled in at the end of the session.

### D8. Parallel sub-agents in separate worktrees, working from a written contract

- **When:** once the core domain compiled
- **Area:** agent setup
- **Context:** the remaining work (REST layer, web UI, test suites, container and CI setup) was
  large but separable, and the developer asked to run what could be parallel on cheaper Claude
  Opus 5.5 sub-agents to save time and tokens.
- **Options considered:** continue in one session; fan out immediately; first fix the shared
  interfaces in writing, then fan out.
- **Choice:** the lead agent wrote `CLAUDE.md` (conventions) and `docs/api-contract.md` (every
  endpoint and JSON shape), committed the core, then started Opus sub-agents in separate git
  worktrees, each with a disjoint set of files, and merged their branches with merge commits.
- **Why:** the contract lets the API and the UI be built at the same time without either waiting
  for the other; disjoint files keep merges trivial; merge commits keep the history unrewritten.
  Trade-off: a sub-agent sees only its brief, so anything missing from the contract surfaces at
  merge time.
- **Agent's role:** the developer asked for parallel sub-agents; the lead agent chose the split,
  wrote the briefs and reviewed and merged the results.
- **Commits:** see `git log --grep="Decision: D8"`
- **Looking back:** filled in at the end of the session.

## Extensions

Filled in as they are built.

## Anything else

Filled in at the end of the session: known limitations and what would come next.
