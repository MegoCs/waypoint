# Work log

The decisions that shaped Waypoint, and why. Every commit that carries a decision out ends with a
`Decision: D<n>` trailer, so `git log --grep="Decision: D4" --oneline` lists the code behind it.

**How this was built, stated plainly.** This entry was built outside the hackathon timeline, on
14 Dec 2026, in one coding-agent session rather than over five days. The developer asked the agent
to take the brief over end to end at production standard; the agent made the decisions below and
wrote the code. "When" gives the order within that session, "Agent's role" says who decided what,
and the "Looking back" lines were written at the end.

## About your build

| | |
|---|---|
| Stack you built in | Java 25, Spring Boot 4.2 (home stack: C# / .NET, distance: close) |
| Interface (API, CLI, UI, other) | REST API (OpenAPI at `/docs`) and a web UI served by the same service |
| Coding agent(s) and model(s) | Claude Code (desktop app): Claude Fable 5.2 as lead, eight Claude Opus 5.5 sub-sessions for parallel work (D8) |
| LLM used in the agent feature | Claude Opus 5.5 (`claude-opus-5-5`) through the official Anthropic Java SDK; the model is configurable |
| Extensions built, if any | See "Extensions" at the end of this file |

## Decisions

### D1. Java 25 with Spring Boot 4.2, not Kotlin

- **When:** session start, before any code
- **Area:** architecture
- **Context:** the "close" tier offers Java or Kotlin; entries are scored on idiomatic code.
- **Options considered:** Kotlin with Ktor; Kotlin with Spring Boot; Java 25 with Spring Boot.
- **Choice:** Java 25 (current LTS) with Spring Boot 4.2, built with Maven.
- **Why:** modern Java covers this domain without a second language's idioms to get wrong: records
  for values, sealed interfaces with pattern-matching `switch` for outcomes such as "the agent
  answered / was unavailable", virtual threads for blocking LLM calls. Spring Boot is the stack's
  mainstream framework, so reviewers know its conventions. Trade-off: more ceremony than Kotlin.
- **Agent's role:** agent's choice; the developer asked only for a production-grade result.
- **Commits:** `3d8abfc`
- **Looking back:** same choice. Boot 4.2 is recent (Jackson 3, modular starters), so several APIs
  had to be learned from the compiler instead of memory; that cost time but no design changes.

### D2. One service that serves both a REST API and a no-build web UI

- **When:** session start
- **Area:** interface
- **Context:** any interface is allowed, but five capabilities must fit a three-minute video.
- **Options considered:** API only, shown with curl or Swagger; server-rendered pages next to the
  API; a separate React front end; a static ES-module UI that talks only to the public API.
- **Choice:** a versioned REST API with OpenAPI docs, plus a static UI that uses only that API.
- **Why:** the UI makes the demo legible, and as a plain API client it adds no second backend
  surface to test. No Node toolchain. Trade-off: hand-written JavaScript without a framework.
- **Agent's role:** agent's decision. Server-rendered pages would have duplicated every use case.
- **Commits:** `df1dad0` (contract), `d58da76` (controllers), `29ae7fe`..`6d97c07` (UI), 32 in all
- **Looking back:** same choice. Writing `docs/api-contract.md` first let API and UI be built at
  the same time. The UI infers "fallback was used" from a notice; a flag would be cleaner.

### D3. PostgreSQL with Flyway and hand-written SQL through `JdbcClient`

- **When:** session start
- **Area:** data
- **Context:** profiles, goals, paths and their history must survive restarts and concurrent edits.
- **Options considered:** in-memory or H2; JPA/Hibernate; Spring Data JDBC; `JdbcClient` with SQL.
- **Choice:** PostgreSQL 18, schema owned by Flyway, repositories written with `JdbcClient`,
  optimistic locking on the learner, row locks for path changes, tests on Testcontainers.
- **Why:** the model is small and the interesting behaviour is in the planner, not in mapping.
  Explicit SQL keeps every query and lock visible, and check constraints repeat the domain's
  invariants. Trade-off: more repository code, and Docker is needed to run and test.
- **Agent's role:** agent's decision. It first leaned towards Spring Data JDBC and dropped it
  because path steps need stable ids across replans.
- **Commits:** `3d8abfc`, `2ea20e2`, `a4b40b6`, `24227f1`, `92128c2`
- **Looking back:** same choice. Explicit SQL made a lost update (`cedda87`) and a lock-order
  deadlock (`5bf8ca1`), both found by concurrency tests, visible and fixable.

### D4. The graph's parent link means "builds on", and it works in both directions

- **When:** while modelling the domain, before the planner
- **Area:** data
- **Context:** `skills.json` only gives `parent_id`, and the gap analysis must "start from the
  skill graph", so the meaning given to that link decides how much the graph contributes.
- **Options considered:** a flat catalogue of names; a parent as a hard prerequisite at the
  child's level; a parent as a foundation one level below the child, implied by knowing the child.
- **Choice:** the third. Requiring a skill adds its ancestors as removable `PREREQUISITE`
  requirements (one level lower, at most intermediate); stating a skill implies a level of its
  ancestors; sibling skills shorten each other's early steps.
- **Why:** it makes the service skip what the learner already knows: a Spring Boot developer is
  not sent to beginner Java. The graph is imperfect (Kotlin sits under Android), so prerequisites
  are ordinary requirements the learner can remove, and inferred levels are shown as inferred.
- **Agent's role:** agent's design. It first expanded prerequisites inside the gap calculation and
  changed to stored, removable requirements because the brief says skills "can be added or removed".
- **Commits:** `2ea20e2`, `0a27795`, `c752e29`, `deced34`, `5170567`, `d545887`
- **Looking back:** same rule, but the first version did not raise an existing weak foundation
  when a harder skill was added later; a sub-session's tests caught it (`5170567`). Cross-family
  transfer (C# to Java) is not in the graph at all and is left to the LLM coach (D6).

### D5. Planning is deterministic, and a path is replanned in place with a recorded history

- **When:** while designing the path
- **Area:** architecture
- **Context:** the progress check must tell "what happens if the path changes".
- **Options considered:** regenerate and discard on every change; a full snapshot per revision;
  one path, reconciled with a fresh plan, with every difference appended to a history table.
- **Choice:** one path per learner. `PathPlanner` is a pure function to ordered steps (one per
  skill level, topological order with a fixed tie-break). `LearningPath.replan` keeps finished
  steps, keeps ids of steps still wanted and their tailoring unless a change made the advice stale,
  and records each change with its reason. Profile changes replan through a `LearnerChanged` event.
- **Why:** the learner sees why the path changed, progress is never lost, and the same input
  gives the same plan. Trade-off: old revisions can only be seen as changes.
- **Agent's role:** agent's design, including that finishing a step raises the profile level.
- **Commits:** `a4b40b6`, `b9ed4cb`, `36d772c`, `bad740f`, `5bf8ca1`, `c0381b9`, `98e5802`, `f164da8`
- **Looking back:** same choice. "Deterministic" was not quite true at first: removals were
  recorded in hash order (`b9ed4cb`). I would group the history by revision in the API.

### D6. The LLM proposes, the service decides

- **When:** before writing any LLM code
- **Area:** agent feature
- **Context:** the agent feature is scored "including when an LLM call fails", and an LLM can also
  succeed with a wrong answer: an invented skill, an absurd estimate.
- **Options considered:** the LLM writes the path as free text; a tool-calling agent that edits
  state itself; structured-output calls validated and applied by ordinary code, with fallbacks.
- **Choice:** two structured-output features. The goal interpreter maps a free-text goal to graph
  skills with levels and reasons; the step coach tailors steps and proposes a time saving from
  knowledge the graph lacks. Unknown skills are dropped, a saving must name skills the learner
  has and is capped at 50 percent, unusable text is rejected per step. With no usable answer,
  rules or standard guidance answer and the response says so; stored results carry their source.
- **Why:** the LLM does work rules cannot, but cannot corrupt state, and its absence degrades the
  experience instead of breaking it. Trade-off: less "agentic"; no follow-up questions.
- **Agent's role:** agent's design, following the Claude API guidance bundled with the coding
  agent (structured outputs, default model, server-side refusal fallbacks).
- **Commits:** `100f181`, `1ee6e3d`, `3c6d9a9`, `2eeef56`, `fb749fe`, `2dd8d13`, 19 in all
- **Looking back:** same design. Tests with a scripted LLM and the real SDK against a stub server
  found ten defects (a NUL character, a null id, wrong reasons). Run against live Claude only
  at the very end; that found advice for an old goal surviving a goal change (`c0381b9`, D5).

### D7. One gateway for every LLM call, and never inside a database transaction

- **When:** together with D6
- **Area:** architecture
- **Context:** an LLM call takes seconds, can hang, and fails for many unrelated reasons.
- **Options considered:** try/catch at each call site; declarative retry and resilience
  annotations; a single gateway that returns a sealed result type.
- **Choice:** `AgentGateway.ask` returns `AgentResult` (`Answered` or `Unavailable`) and never
  throws. It applies a deadline on a virtual thread, a circuit breaker that counts only real
  outages, metrics, and optional fault injection. Services call it between transactions.
- **Why:** a sealed result makes the compiler check that every caller handles failure, and a slow
  LLM never holds a connection or a lock. Trade-off: tailoring lands in a second transaction, so
  advice is matched to steps by key and ignored for steps that no longer exist.
- **Agent's role:** agent's design.
- **Commits:** `100f181`, `70a2498`, `724d43c`, `4cb478e`, `3afecd7`, `4e014b1`, 13 in all
- **Looking back:** same choice. The first version assumed the SDK throws without credentials; it
  sends the request anyway, so the status wrongly said online. A startup check replaced the
  assumption (`4cb478e`). A revoked key still shows online until calls fail.

### D8. Parallel sub-sessions in separate worktrees, working from a written contract

- **When:** once the core domain compiled
- **Area:** agent setup
- **Context:** the rest (REST tests, UI, test suites, delivery) was large but separable, and the
  developer asked for parallel work on Claude Opus 5.5 to save time and lead-model tokens.
- **Options considered:** one session; fan out at once; agree interfaces in writing first.
- **Choice:** the lead wrote `CLAUDE.md` and `docs/api-contract.md`, committed the core, then
  started five Opus sessions in separate git worktrees with disjoint files, sent each a second
  round of fixes for what it had found, and merged every branch with a merge commit.
- **Why:** the contract lets API and UI be built at once; disjoint files keep merges trivial;
  merge commits keep the history unrewritten. Trade-off: a session sees only its brief.
- **Agent's role:** the developer asked for parallel sub-sessions and corrected the lead when it
  first used invisible background agents; the lead chose the split, wrote the briefs and merged.
- **Commits:** `df1dad0`, `d82499e`, and the eleven merge commits from `a361da6` to `d89269a`
- **Looking back:** worth it: 877 tests and about twenty production fixes arrived in parallel.
  Not free: controllers were written twice (merge `2bb35af` keeps one), two sessions fixed one
  race differently, and a flaky test only failed on the merged tree. Round two named file owners: no conflicts.

### D9. A secret access key per learner instead of accounts

- **When:** after the first public push and the live test
- **Area:** security
- **Context:** any caller could read or change any learner, and one endpoint listed them all.
- **Options considered:** leave it open; accounts with passwords; an identity provider; a key.
- **Choice:** creating a learner returns a random access key once. The service stores its hash and
  every request for that learner must send the key. The listing is gone; the UI remembers its own.
- **Why:** closes the hole without storing passwords or adding a sign-in the brief does not ask
  for. Trade-off: a lost key is a lost profile; no sharing, no recovery.
- **Agent's role:** the developer asked that no known gap be left; the agent chose the design.
- **Commits:** `89d5d9e`, `0f0437a`, `56f4710`, `9c0f39c`, `0b7b5e2`, `c6aa3f1`, 19 in all
- **Looking back:** right size for this service. Its tests found the web server logging a malformed
  `Authorization` header, key included (`705892d`). Registration is only limited globally.

## Extensions

- **Failure drills:** an endpoint simulates an LLM outage or timeout; the page shows the state.
- **Goal templates:** sixteen ready-made goals that need no LLM.
- **Transfer-aware estimates:** related skills and validated LLM savings shorten steps.
- **Operations:** container image, compose, JSON logs, health probes, Prometheus metrics, CI.

## Anything else

- **Live Claude:** checked at the end (a goal in 5 to 7 s, eight steps tailored in about 20 s);
  refusal fallbacks are not verified. **Demo video:** one take, driven and captioned by a script.
- **Known limitations:** a lost access key cannot be recovered; registration is limited globally,
  not per client; one LLM vendor; setting a goal waits for the LLM; estimates are heuristics.
- **Next:** key rotation and recovery, an evaluation set for the two prompts, streaming.
