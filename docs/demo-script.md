# Demo script

A screen recording of 2:50 that shows the five core capabilities, then the LLM failing, the fallback
answering, and the recovery. The learner is Sam, a C# developer who wants to become a Java backend
engineer.

## Before recording

1. Put a Claude API key in `ANTHROPIC_API_KEY` in the shell, off camera. Never show it on screen.
2. Start from an empty database with fault injection enabled (Git Bash, macOS or Linux):

   ```bash
   docker compose --profile app down -v
   WAYPOINT_AGENT_FAULT_INJECTION_ENABLED=true docker compose --profile app up --build
   ```

   `down -v` deletes all Waypoint data of this compose project.
3. Open <http://localhost:8080>. The bar at the top must show **AI online** and the **Simulate LLM
   failure** switch on **None**. If the switch is missing, fault injection is not enabled.
4. "AI online" is not proof that the key works. Set any free-text goal on a throwaway learner, check
   that it is marked **AI**, and delete the learner.
5. Create the learner: name `Sam`, `8` study hours a week. Add these skills:

   | Skill | Level | Years |
   |---|---|---|
   | C# | Advanced | 8 |
   | MSSQL | Intermediate | 6 |
   | Git | Intermediate | 8 |

6. Have the goal text below ready to paste. Close other tabs and turn off notifications.

Claude's answers differ between runs, so do one full rehearsal. Waiting for Claude can take longer than
the script allows; speed up those seconds in the edit and say so on screen.

## Recording

### 0:00 to 0:10 Opening

- **Show:** Sam's profile.
- **Say:** "Waypoint plans a learning path from the skills you have to the goal you want. It is built in
  Java 25 and Spring Boot 4.2."

### 0:10 to 0:25 Skill profile

- **Do:** in the profile, add `REST API`, Intermediate, 6 years.
- **Notice:** every skill has a level and years of experience, chosen from the skill graph.

### 0:25 to 0:50 Agent feature: the goal

- **Do:** under "Describe it in your own words", choose the kind for a role and enter:
  - Goal: `Backend Engineer (Java)`
  - Description: `Build and run HTTP services in containers with Spring Boot and PostgreSQL.`

  Click **Set goal**.
- **Notice:** the goal is marked **AI**, with a summary written for Sam. Claude chose the skills and
  levels, and the service checked each one against the skill graph.

### 0:50 to 1:10 Gap analysis

- **Do:** in the **Gap** tab, point at SQL, then at a "Foundation" skill if there is one. Add `Redis` at
  Beginner with **Add to goal**. Remove one skill Sam does not care about (not Java or Docker).
- **Notice:** SQL is partly known although Sam never listed it: MSSQL implies it. Each skill gives its
  target level, hours and where it came from.

### 1:10 to 1:40 Learning path

- **Do:** click **Generate learning path**. Open the first Java step.
- **Notice:** the steps are in order, with hours and dates. The step is marked **AI-tailored**. "What you
  can skip" explains what carries over from C#, and the standard hours are struck through next to the
  shorter estimate.

### 1:40 to 2:05 Progress check

- **Do:** click **Mark as done** on the next step. Then set Docker to Intermediate in the profile, and
  click **See what changed**.
- **Notice:** the finished step raised Sam's level and the following step is now next. The Docker steps
  are gone, the finished step is still there, and the history says why: "Profile updated: Docker is now
  Intermediate".

### 2:05 to 2:30 The LLM fails

- **Do:** set **Simulate LLM failure** to **Outage**. Click **Change goal**, then **Set goal** with the
  same text.
- **Notice:** there is no error page. The notice "Rules answered instead of the AI" gives the reason, the
  goal is marked **Rules**, the gap is filled in, and the finished step is still done.

### 2:30 to 2:50 Recovery

- **Do:** set the switch back to **None** and click **Ask the AI again**.
- **Notice:** the goal is marked **AI** again and nothing was lost.
- **Say:** "The LLM proposes, the service decides. Without the LLM you still get a path."

## If something goes wrong

- **The bar shows "AI degraded".** Three calls in a row failed and the circuit breaker is open. Set the
  switch to **None**, wait 30 seconds and ask the AI again; the first call that succeeds closes it. The
  script causes only one failure, so this should not happen in a clean run.
- **No Docker steps to remove.** Claude did not ask for Docker this time. Raise another skill that still
  has steps on the path instead.
- **The goal is marked "Rules" with the switch on "None".** The real call failed. The notice gives the
  reason; check the key first.
