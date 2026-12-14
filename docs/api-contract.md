# HTTP API contract (v1)

Base path `/api/v1`. JSON in and out. Enums are upper-case strings. Timestamps are ISO-8601 UTC
instants, dates are `YYYY-MM-DD`. Ids of learners, paths and steps are UUIDs; skill ids are the
integers of the skill graph.

Errors are RFC 9457 problem details (`application/problem+json`):

```json
{ "type": "about:blank", "title": "Not Found", "status": 404,
  "detail": "There is no learner with id …", "instance": "/api/v1/learners/…",
  "errors": [ { "field": "weeklyHours", "message": "must be between 1 and 80" } ] }
```

`errors` is present only for validation failures (400).

| Status | When |
|---|---|
| 400 | malformed JSON, failed validation, unknown template id, a domain rule rejected the input |
| 401 | a learner's data was requested without a bearer credential (see Access) |
| 403 | the access key is not this learner's key |
| 404 | unknown learner, skill, step, or the learner has no path yet |
| 429 | too many learners are being registered (`POST /learners`); `Retry-After` says when to try again |
| 409 | the learner has no goal yet (gap, requirements, path need one); concurrent modification |

Levels: `BEGINNER`, `INTERMEDIATE`, `ADVANCED`, `EXPERT` (`NONE` appears only as a current level).

## Access

A learner's data belongs to whoever holds that learner's access key. `POST /learners` returns the
key once, in `accessKey`; the service keeps only a SHA-256 hash of it and can never show it again.
Every other request whose path starts with `/learners/{id}` must send
`Authorization: Bearer <accessKey>`.

- No `Authorization` header, or one that is not a bearer credential: 401 with
  `WWW-Authenticate: Bearer`.
- A bearer credential for a learner that does not exist: 404.
- A bearer credential that is not this learner's key: 403.
- A learner id that is not a UUID: 401 without a credential, 400 with one.
- A method the path does not support answers 405 whether or not a key is sent; no data is involved.

The key is `wp_` followed by 43 URL-safe characters (256 random bits). It is never logged and never
appears in a URL. Reference data, `/agent`, `/agent/fault-injection`, the docs and the actuator
endpoints need no key. There is no endpoint that lists learners. A learner created before access
keys existed has no key and cannot be opened.

## Reference data

### `GET /skills` → 200

```json
[ { "id": 56, "name": "Java", "parentId": null }, { "id": 80, "name": "Spring Boot", "parentId": 56 } ]
```

Sorted by name.

### `GET /goal-templates` → 200

```json
[ { "id": "backend-java", "kind": "ROLE", "title": "Backend Engineer (Java)", "description": "…",
    "skills": [ { "skillId": 56, "skillName": "Java", "level": "ADVANCED" } ] } ]
```

## Learners (capability: skill profile)

### `LearnerView`

```json
{
  "id": "…", "displayName": "Ada", "weeklyHours": 6, "createdAt": "2026-12-14T01:00:00Z",
  "skills": [ { "skillId": 91, "skillName": "C#", "level": "ADVANCED", "yearsOfExperience": 6.0 } ],
  "goal": {
    "kind": "ROLE", "title": "Backend Engineer (Java)", "description": "…",
    "analysis": { "source": "AGENT", "summary": "…", "notice": null }
  }
}
```

`goal` is `null` until one is set. `analysis.source` is `AGENT` (LLM), `RULES` (rule-based
fallback) or `TEMPLATE`. `analysis.notice` is a message for the learner, set for example when the
LLM was unavailable and the fallback answered. `skills` is sorted by skill name.

| Method and path | Body | Result |
|---|---|---|
| `POST /learners` | `{ "displayName", "weeklyHours", "skills": [ { "skillId", "level", "yearsOfExperience" } ] }` (`skills` optional) | 201, `Location` header, `{ "accessKey": "wp_…", "learner": LearnerView }`; needs no key |
| `GET /learners/{id}` | | 200 `LearnerView` |
| `PUT /learners/{id}` | `{ "displayName", "weeklyHours" }` | 200 `LearnerView` |
| `DELETE /learners/{id}` | | 204 |
| `PUT /learners/{id}/skills/{skillId}` | `{ "level", "yearsOfExperience" }` (`yearsOfExperience` optional, default 0) | 200 `LearnerView` |
| `DELETE /learners/{id}/skills/{skillId}` | | 200 `LearnerView` |
| `PUT /learners/{id}/goal` | either `{ "kind", "title", "description" }` (`description` optional) or `{ "templateId" }` | 200 `LearnerView` |

Validation: `displayName` 1 to 100 characters; `weeklyHours` 1 to 80; `level` one of the four
levels; `yearsOfExperience` 0 to 60; goal `title` 1 to 200 characters, `description` up to 4000.
A goal body must have either `templateId` or both `kind` and `title`.

Setting a free-text goal calls the LLM and may take several seconds. It always succeeds: when the
LLM is unavailable the rule-based interpreter answers and `analysis.notice` says so.

Setting the same goal again (same kind, title and description, or the same template) is a retry of
its interpretation, not a new direction: requirements the learner set by hand in the gap are kept,
and skills the learner removed from the gap stay removed, together with the foundations that only
they needed. A different goal starts from its own
requirements only.

## Gap (capability: gap analysis)

### `GapView`

```json
{
  "goalTitle": "Backend Engineer (Java)",
  "summary": { "missing": 3, "partial": 2, "met": 4, "totalHours": 310 },
  "items": [ {
    "skillId": 80, "skillName": "Spring Boot",
    "currentLevel": "NONE", "inferredFrom": null,
    "targetLevel": "INTERMEDIATE", "status": "MISSING",
    "origin": "AGENT", "rationale": "…", "estimatedHours": 40
  } ]
}
```

`status`: `MISSING` (not known at all), `PARTIAL` (known below target), `MET`. Items come open gaps
first. `inferredFrom` is `{ "skillId", "skillName" }` when the current level was inferred from a
skill the learner stated (knowing Spring Boot implies some Java), otherwise `null`. `origin`:
`AGENT`, `RULES`, `TEMPLATE`, `MANUAL` or `PREREQUISITE`. `rationale` is nullable.

| Method and path | Body | Result |
|---|---|---|
| `GET /learners/{id}/gap` | | 200 `GapView` |
| `PUT /learners/{id}/gap/skills/{skillId}` | `{ "targetLevel" }` | 200 `GapView`; adds the skill to the goal's requirements or changes its target |
| `DELETE /learners/{id}/gap/skills/{skillId}` | | 200 `GapView`; removes the skill from the requirements, and with it the foundations that only this skill needed |

All three answer 409 when the learner has no goal.

## Path (capabilities: learning path, progress check)

### `PathView`

```json
{
  "id": "…", "revision": 3,
  "notice": null,
  "progress": {
    "totalSteps": 12, "completedSteps": 2, "percentComplete": 9,
    "hoursCompleted": 25, "hoursRemaining": 262,
    "projectedCompletion": "2027-10-11", "complete": false, "nextStepId": "…"
  },
  "steps": [ {
    "id": "…", "position": 0, "skillId": 56, "skillName": "Java",
    "fromLevel": "NONE", "toLevel": "BEGINNER", "status": "DONE",
    "baseHours": 15, "estimatedHours": 10,
    "completedAt": "2026-12-14T01:05:00Z", "projectedFinish": null,
    "addedInRevision": 1, "next": false,
    "guidance": {
      "source": "AGENT",
      "focus": [ "…", "…" ], "practice": "…", "doneWhen": "…",
      "transferNote": "You know C#, so …"
    }
  } ],
  "changes": [ {
    "revision": 3, "kind": "STEP_ADDED", "skillId": 13, "skillName": "Docker",
    "toLevel": "BEGINNER", "reason": "Requirement set: Docker at Beginner",
    "occurredAt": "2026-12-14T01:10:00Z"
  } ]
}
```

`steps` holds finished steps first (in completion order), then pending steps in the order to take
them. `next` is true for exactly the first pending step. `projectedFinish` is a date for pending
steps and `null` for finished ones; `completedAt` is the reverse. `guidance.source` is `AGENT`
(tailored by the LLM coach) or `RULES` (standard guidance); `guidance.transferNote` is nullable.
`notice` is a message about this request, set for example when the LLM coach was unavailable, or
when the goal or profile changed while the coach was answering and its advice was left out.
`changes` is the path's history, newest first (up to 50); `kind` is `PATH_CREATED`, `STEP_ADDED`,
`STEP_REMOVED`, `STEP_COMPLETED` or `EFFORT_ADJUSTED`; `skillId`, `skillName` and `toLevel` are
`null` for `PATH_CREATED`. `progress.projectedCompletion` is `null` when nothing is pending.

| Method and path | Result |
|---|---|
| `POST /learners/{id}/path` | 200 `PathView`. Creates the path or replans it, then asks the LLM coach to tailor the next steps. With the query parameter `tailor=false` the coach is not asked and the answer is immediate; call `/path/tailoring` afterwards. 409 without a goal |
| `GET /learners/{id}/path` | 200 `PathView`; 404 when no path has been generated |
| `POST /learners/{id}/path/steps/{stepId}/completion` | 200 `PathView`. Marks the step done (idempotent), raises the learner's skill level and replans |
| `POST /learners/{id}/path/tailoring` | 200 `PathView`. Asks the LLM coach to tailor the next pending steps that still have standard guidance, at most 8 per request; also the way to retry after an LLM failure |

The path follows the profile: changing skills, the goal or the gap's requirements replans an
existing path in the same request, and `changes` records what was added or removed and why.

Tailored guidance is advice for one goal and one profile. When the goal is replaced by a different
one, or a skill is removed from the profile or its level is lowered, the advice can no longer be
trusted: pending tailored steps go back to standard guidance and the planner's estimate, a change of
hours is recorded as `EFFORT_ADJUSTED` with the reason, and the steps can be tailored again. Adding
a skill or raising a level keeps the advice.

## Agent (capability: agent feature)

### `GET /agent` → 200

```json
{ "state": "ONLINE", "model": "claude-opus-5-5", "detail": "…",
  "lastFailure": { "operation": "tailor-steps", "reason": "…", "at": "2026-12-14T01:00:00Z" },
  "faultInjection": "NONE" }
```

`state`: `ONLINE`, `DEGRADED` (the LLM keeps failing, rules answer for now) or `OFF` (no LLM
configured). `lastFailure` is nullable. `faultInjection` is `null` unless fault injection is
enabled by configuration; then it is `NONE`, `OUTAGE` or `TIMEOUT`.

### `PUT /agent/fault-injection`

Body `{ "fault": "NONE" | "OUTAGE" | "TIMEOUT" }` → 200 with the agent status. Simulates LLM
failures for demos. Answers 404 unless `waypoint.agent.fault-injection.enabled=true`.

## Elsewhere

- `/` serves the web UI, `/docs` the Swagger UI, `/v3/api-docs` the OpenAPI document.
- `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/prometheus`.
