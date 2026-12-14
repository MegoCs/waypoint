# Waypoint

Waypoint turns the skills you have and the goal you want into a learning path. You describe yourself
("eight years of C#, some Docker") and a goal ("Backend Engineer (Java)"); it works out which skills
are missing, puts them in an order that makes sense, estimates the hours, and keeps the path up to
date as you make progress or change your mind. Claude interprets the goal and tailors the steps to
what you already know. When Claude is unavailable, rules take over and the service says so.

**Stack built in: Java 25, Spring Boot 4.2.** Home stack: C# / .NET. Also used: PostgreSQL 18, Flyway,
Maven, the Anthropic Java SDK. The web UI is static files served by the same service.

## Run it

You need Docker. With nothing else installed:

```bash
docker compose --profile app up --build
```

Then open <http://localhost:8080> for the web UI and <http://localhost:8080/docs> for Swagger UI.
The first build downloads the build image and all dependencies and takes a few minutes. If port 8080 is taken,
set `WAYPOINT_PORT`. `docker compose --profile app down -v` stops everything and deletes the data.

Two more ways, for development. Both also need a JDK 25, with `JAVA_HOME` pointing to it:

```bash
# PostgreSQL from compose.yaml, started for you and kept between runs
./mvnw spring-boot:run

# A throwaway Testcontainers PostgreSQL, gone when the service stops
./mvnw spring-boot:test-run
```

On Windows, `mvnw.cmd` can fail on its first run when antivirus software locks the freshly unpacked
Maven directory. Running `./mvnw` once from Git Bash gets past it.

### Turn on the Claude features

The service works without Claude credentials; goals are then interpreted by rules, steps carry standard
guidance, and the page says so. To use Claude, provide credentials in one of these ways:

- Set `ANTHROPIC_API_KEY` in the shell that starts the service. This works for all three commands. For
  `docker compose` you can also put it in a `.env` file; see [.env.example](.env.example).
- Run `ant auth login` once. This works for the two Maven commands; a container cannot see the login.

Credentials are only ever read from the environment, never from the application's configuration.
Set `WAYPOINT_AGENT_MODE=off` to never call Claude at all.

## What it does

| Capability | In the web UI | API, under `/api/v1` |
|---|---|---|
| Skill profile | Profile and goal panels | `POST /learners`, `PUT /learners/{id}/skills/{skillId}`, `PUT /learners/{id}/goal` |
| Gap analysis | Gap tab | `GET /learners/{id}/gap`, `PUT` and `DELETE /learners/{id}/gap/skills/{skillId}` |
| Learning path | Path tab | `POST` and `GET /learners/{id}/path` |
| Progress check | Path and Progress tabs | `POST /learners/{id}/path/steps/{stepId}/completion`; `progress` and `changes` in every path response |
| Agent feature | Goal panel, step guidance, AI status bar | `PUT /learners/{id}/goal` with a free-text goal, `POST /learners/{id}/path/tailoring`, `GET /agent` |

- **Skill graph.** A skill builds on its parent in `skills.json`. Asking for Spring Boot therefore asks
  for some Java, and already knowing Spring Boot implies some Java. Both are shown as such, and
  requirements can be added, changed or removed.
- **Path.** One step per skill level, ordered so that foundations come first. The same input always
  gives the same plan.
- **Progress.** Finishing a step raises the level in your profile. When the profile, goal or
  requirements change, the path is replanned in place: finished steps stay, and every added or
  removed step is recorded with its reason.
- **Agent.** Claude does what the graph cannot: it maps a goal written in your own words to skills and
  levels, and it knows that C# shortens a Java step. Its advice belongs to one goal and one profile:
  when you choose a different goal, or remove or lower a skill it relied on, the affected steps go back
  to standard guidance and can be tailored again.
- **Access.** Creating a learner returns an access key once. Every request for that learner must send
  it as a bearer token; the service stores only its hash, and no endpoint lists learners. The web UI
  keeps the keys of its own profiles in the browser, so there is nothing to sign in to.

The full contract is in [docs/api-contract.md](docs/api-contract.md), and a walkthrough in
[docs/demo-script.md](docs/demo-script.md).

## When the LLM fails

The LLM proposes and the service decides. No feature depends on an LLM call succeeding.

| What happens | What the service does |
|---|---|
| Timeout, outage, rate limit, rejected or missing credentials | A rule-based interpreter sets the goal's requirements; steps keep their standard guidance |
| Claude declines the request, or the answer is cut off or malformed | The same |
| The answer names skills that do not exist | Those are dropped; if none are left, the rules answer |
| Claude claims an unrealistic time saving | It is capped at 50 percent, and ignored unless it names skills you really have |

In each of these cases except the last, the response carries a `notice` that tells the learner what
happened. Goals and steps also record whether they came from `AGENT` or `RULES`.

Every call goes through one class, `AgentGateway`. It returns a sealed `AgentResult`, either
`Answered` or `Unavailable`, and never throws, so the compiler makes each caller handle the failure.
It also enforces a deadline (45 seconds by default) and a circuit breaker: after three outages in a
row, calls are skipped for 30 seconds and the fallback answers at once. LLM calls never run inside a
database transaction. A path is planned and saved before Claude is asked to tailor it. Decisions D6
and D7 in the [work log](.worklog/README.md) give the reasoning.

### See it fail

Start the service with fault injection enabled (in PowerShell, set the variable with `$env:` first):

```bash
WAYPOINT_AGENT_FAULT_INJECTION_ENABLED=true docker compose --profile app up --build
```

Then switch a simulated failure on (`OUTAGE` or `TIMEOUT`) and later off (`NONE`), with
"Simulate LLM failure" in the UI or with:

```bash
curl -X PUT http://localhost:8080/api/v1/agent/fault-injection \
  -H 'Content-Type: application/json' -d '{"fault":"OUTAGE"}'
```

Set a free-text goal while the outage is on: it succeeds, its source is `RULES`, and the notice says
why. After three failed calls in a row `GET /api/v1/agent` reports `DEGRADED`. Faults are raised where
the real call would be made, so the circuit breaker and the metrics treat them like real ones. Without
the variable the endpoint does not exist.

The AI has to be on for this, because with the AI off there is no call to fail. If you have no
credential, start the service with a placeholder such as `ANTHROPIC_API_KEY=placeholder`. Simulated
faults are raised before Claude is contacted, so the outage behaves the same; with the fault off, Claude
rejects the placeholder and the rules answer again.

### Refusal fallbacks

By default the service asks the Claude API to answer with another Claude model when the configured one
declines a request. Only some models support this. Switch it off with
`WAYPOINT_AGENT_REFUSAL_FALLBACKS=false`.

## Configuration

Set these as environment variables. `compose.yaml` passes the `WAYPOINT_` variables on to the container.

| Variable | Default | Meaning |
|---|---|---|
| `ANTHROPIC_API_KEY` | none | Claude credentials, read by the Anthropic SDK |
| `WAYPOINT_AGENT_MODE` | `auto` | `auto` uses Claude, `off` never calls it |
| `WAYPOINT_AGENT_MODEL` | `claude-opus-5-5` | Claude model id |
| `WAYPOINT_AGENT_EFFORT` | `low` | How hard the model thinks: `low`, `medium` or `high` |
| `WAYPOINT_AGENT_DEADLINE` | `45s` | The longest a request waits for Claude, retries included |
| `WAYPOINT_AGENT_REFUSAL_FALLBACKS` | `true` | Let another Claude model answer when the configured one declines |
| `WAYPOINT_AGENT_FAULT_INJECTION_ENABLED` | `false` | Expose the endpoint that simulates LLM failures |
| `WAYPOINT_REGISTRATION_LIMIT_PER_MINUTE` | `60` | How many learners may register per minute, all callers together |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/waypoint` | Database; compose sets it for the container |
| `SPRING_DATASOURCE_USERNAME` | `waypoint` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | `waypoint` | Database password, for local development only |
| `WAYPOINT_PORT` | `8080` | Host port, with compose only |

The remaining settings, such as the circuit breaker's, are in
[application.yaml](src/main/resources/application.yaml). The `prod` profile, which the compose `app`
service uses, logs JSON, hides error details, and has no database defaults: without the three
datasource variables the service refuses to start.

Health is at `/actuator/health` (with `/liveness` and `/readiness` below it) and metrics are at
`/actuator/prometheus`; `waypoint_agent_calls_total` counts LLM calls by operation and outcome,
and `waypoint_registration_rejections_total` counts registrations over the limit.

## Architecture

Packages are by feature and depend on each other in one direction only: `skill` ← `goal` ← `learner` ←
`gap` ← `path` ← `agent`. The domain defines the interfaces `GoalInterpreter` and `StepCoach`; `agent`
implements them, so nothing else knows that an LLM exists.

```mermaid
flowchart LR
  client["Web UI or API client"]

  subgraph learner
    LS["LearnerService"]
  end
  subgraph goal
    GI["GoalInterpreter"]
    RB["RuleBasedGoalInterpreter"]
  end
  subgraph path
    PS["PathService"]
    PP["PathPlanner"]
    SC["StepCoach"]
  end
  subgraph agent
    AGI["AgentGoalInterpreter"]
    ASC["AgentStepCoach"]
    GW["AgentGateway: deadline, circuit breaker, metrics"]
  end
  claude["Claude API"]
  db[("PostgreSQL")]

  client -- "set goal" --> LS
  LS -- "1. interpret" --> GI
  GI -. "implemented by" .-> AGI
  AGI --> GW
  AGI -- "if unavailable" --> RB
  LS -- "2. save requirements" --> db
  LS -. "3. LearnerChanged event" .-> PS

  client -- "generate path" --> PS
  PS -- "1. plan" --> PP
  PS -- "2. save, 4. save tailoring" --> db
  PS -- "3. tailor next steps" --> SC
  SC -. "implemented by" .-> ASC
  ASC --> GW
  GW --> claude
```

## Tests

```bash
./mvnw verify
```

This runs all 954 tests, checks the formatting and writes a coverage report to `target/site/jacoco`. CI
does the same on every pull request and also builds the container image. Integration tests run against a
real PostgreSQL through Testcontainers, so Docker has to be running. `./mvnw spotless:apply` fixes
formatting.

| Tests in | Count | What they cover |
|---|---|---|
| `path` | 320 | Planning order, replanning, progress, the path's SQL |
| `agent` | 139 | Every kind of LLM failure, validation of answers, circuit breaker, deadline |
| `goal` | 145 | Rule-based interpretation, templates, foundations |
| `service` | 109 | Use cases against PostgreSQL: fallbacks, concurrent changes, kept gap edits, no LLM call inside a transaction |
| `web` | 102 | The HTTP API: the whole journey, access keys on every learner route, validation, error responses |
| `gap`, `learner`, `skill` | 138 | Gap analysis, estimates, the learner profile and its SQL, access keys, the skill graph |
| Application start | 1 | The context starts and the migrations apply |

No test calls Claude and none needs a credential. Most replace the LLM client with a fake; the tests of
the real client run the Anthropic SDK against a local stub server.

**Checked against the live Claude API** (`claude-opus-5-5`, effort `low`), by hand, on 14 Dec 2026:
interpreting a free-text goal took 5 to 7 seconds; a path appeared in well under a second and tailoring
its next eight steps took about 20 seconds in a second request. A real rejection from the API (an account without credit), a simulated outage, a simulated
timeout and the recovery after the circuit breaker's pause all ended in the rule-based answer with a notice.
**Not verified:** refusal fallbacks, because no request was refused, and answer quality beyond reading a
handful of results. The automated tests never call the real API.

## Finding your way around

| Path | Content |
|---|---|
| `src/main/java/io/github/megocs/waypoint` | The service, one package per feature |
| `src/main/resources/data` | The skill graph and the goal templates |
| `src/main/resources/db/migration` | The database schema |
| `src/main/resources/static` | The web UI |
| [.worklog/README.md](.worklog/README.md) | The decisions behind the design, and who made them |
| [.worklog/sessions/](.worklog/sessions/) | Transcripts of the coding-agent sessions, with personal details removed |
| [CLAUDE.md](CLAUDE.md) | Conventions the coding agents worked by |
| [docs/challenge](docs/challenge/README.md) | The hackathon brief |

## Limitations

- **A key, not an account.** A learner's data opens with its access key alone. A lost key cannot be
  recovered, a key cannot be replaced, and a profile cannot be shared without sharing the key.
  Registration is open, limited only by a global rate; limit it per client at your ingress.
- **One LLM vendor.** Only Claude is supported. `LlmClient` is the interface another one would implement.
- **LLM calls are synchronous.** Setting a free-text goal keeps the request open until Claude answers or
  the deadline passes. A path can be generated without waiting (`tailor=false`); the web UI does that
  and asks the coach in a second request.
- **Estimates are heuristics.** Hours are round figures per level, adjusted for related skills. They are
  not based on measurements.
- **The skill graph is simplified.** Each skill has one parent at most, so some foundations are missing
  or odd: Kotlin builds on Android.
