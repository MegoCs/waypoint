# Demo script

A screen recording of under three minutes that shows the five core capabilities. The learner is Sam, a
C# developer who wants to become a Java backend engineer. There are two variants:

- **Variant A, with a Claude credential (2:50).** The AI sets the goal and tailors the steps, then an
  outage is simulated, the rules take over, and the AI recovers. Record this one if you can.
- **Variant B, without a credential (2:25).** The page shows **AI off** and everything runs on rules. It
  shows the capabilities and the fallback, but not what the AI adds.

> **Rehearse variant A once before recording.** Both variants were clicked through in the real UI against
> the real service, variant A with a local stand-in for the Claude API that returned canned answers.
> Against the live API, measured on 14 December 2026, setting a goal took 5 to 7 seconds and tailoring
> eight steps about 20 seconds. The path itself appears in well under a second and the tailoring runs in
> the background, so only setting a goal makes the viewer wait. Steps marked **[live Claude]** show
> something Claude decides or writes; their content differs from run to run.

## Before recording

1. Start from an empty database. The first command deletes all Waypoint data of this compose project.
   The commands are for Git Bash, macOS or Linux.

   Variant A, with the key already in `ANTHROPIC_API_KEY`, set off camera and never shown:

   ```bash
   docker compose --profile app down -v
   WAYPOINT_AGENT_FAULT_INJECTION_ENABLED=true docker compose --profile app up --build
   ```

   Variant B:

   ```bash
   docker compose --profile app down -v
   WAYPOINT_AGENT_MODE=off docker compose --profile app up --build
   ```

2. Open <http://localhost:8080> in a new private window, for every rehearsal. The browser remembers the
   profiles it has opened, so after step 1 a window used before opens with "“Sam” cannot be opened". The
   page now asks for a first profile. Look at the bar at the top.
   - Variant A: it shows **AI online** and the **Simulate LLM failure** switch on **None**. If the switch
     is missing, fault injection is not enabled.
   - Variant B: it shows **AI off** and no switch.
3. Variant A only: "AI online" does not prove that the key works. Create a throwaway learner, set a goal
   in your own words, and check that it is marked **AI**. Then delete the learner (**Edit**, **Delete
   this learner…**, **Delete**). Do not click **Got it** in the notice about the key yet, see step 4.
4. Create the learner: name `Sam`, `8` study hours a week, **Create profile**. The notice "This profile
   opens with a key, not a password" appears above the name. Leave it open: it is part of the opening,
   and once **Got it** is clicked this browser does not show it again. Add these skills:

   | Skill | Level | Years |
   |---|---|---|
   | C# | Advanced | 8 |
   | MSSQL | Intermediate | 6 |
   | Git | Intermediate | 8 |

5. Have the goal text below ready to paste. Make the browser window wide, close other tabs and turn off
   notifications.

Claude's answers differ between runs, so rehearse variant A once in full. Waiting for a goal can take
longer than the script allows; speed up those seconds in the edit and say so on screen.

## Variant A: with a Claude credential

### 0:00 to 0:14 Opening

- **Show:** Sam's profile with the notice about the key. Click **Got it** while speaking.
- **Say:** "Waypoint plans a learning path from the skills you have to the goal you want. It is built in
  Java 25 and Spring Boot 4.2. There are no accounts: a key in this browser opens the profile."

### 0:14 to 0:25 Skill profile

- **Do:** under "Add a skill", type `REST API`, pick it, choose Intermediate, 6 years, and click **Add**.
- **Notice:** every skill has a level and years of experience, and is picked from the skill graph.

### 0:25 to 0:50 Agent feature: the goal [live Claude]

- **Do:** under "Describe it in your own words", leave the kind on **Role** and enter:
  - Goal: `Backend Engineer (Java)`
  - Description: `Build and run HTTP services in containers with Spring Boot and PostgreSQL.`

  Click **Set goal**.
- **Notice:** the goal is marked **AI** and has a short summary. Claude chose the skills and levels, and
  the service checked each one against the skill graph.

### 0:50 to 1:10 Gap analysis [live Claude]

- **Do:** the **Gap** tab is open. Point at SQL, if it is listed. Add `Redis` at Beginner with **Add to
  goal**. Remove one skill Sam does not care about with its ×, but not Java or Docker, and remember which:
  it comes up again at the end.
- **Notice:** Sam never listed SQL, yet has a level in it, "inferred from MSSQL". Each skill says where it
  came from ("Chosen by the AI", "Added by you", "Foundation for …"), and gives its target level and
  hours. Only Redis is certain to appear; the rest is Claude's choice.

### 1:10 to 1:40 Learning path [live Claude]

- **Do:** click **Generate learning path**. The path appears at once and its first step is open. Talk
  through it while the coach works.
- **Notice:** the steps are in order, with hours and dates. The line above them says "The AI coach is
  tailoring your next 8 steps", and those steps are marked **Tailoring…**; a shorter path says fewer.
- **Notice, after about 20 seconds:** the same steps are now marked **AI-tailored**. Where Claude found
  something Sam can build on, "What you can skip" explains it and the standard hours may be struck
  through next to a lower number. The line now counts, for example "8 of 11 pending steps tailored to
  you, 3 with standard guidance", and the button next to it offers the rest: **Tailor the next 3 with
  AI**. Do not click it; it would start another 20 seconds. With eight steps or fewer there is no button.
- **Say:** "The plan comes from rules and is there immediately. The AI then tailors eight steps at a
  time, in the background."

If the coach is still working at 1:40, go on: the next part does not disturb it.

### 1:40 to 2:05 Progress check

- **Do:** click **Mark as done** on the first step. Then add `Docker`, Intermediate, 2 years, to the
  profile, and click **See what changed** in the green bar.
- **Notice:** the finished step raised Sam's level in the profile, and the following step became the next
  one. Adding Docker removed the Docker steps. The history says why: "Profile updated: Docker is now
  Intermediate". If Claude did not ask for Docker, add another skill that still has steps on the path.

### 2:05 to 2:30 The LLM fails

- **Do:** scroll up. Set **Simulate LLM failure** to **Outage**. Click **Change goal**, then **Set goal**;
  the form still has the same text.
- **Notice:** there is no error page. The goal is marked **Rules**, the notice "Rules answered instead of
  the AI" gives the reason, and the gap is filled in by rules. Redis is still in it, "Added by you", and the
  skill removed at 0:50 has not come back. The bar shows the last failure.

### 2:30 to 2:50 Recovery [live Claude]

- **Do:** set the switch back to **None** and click **Ask the AI again** in the goal's notice. The **Gap**
  tab stays open; point at Redis, then open the **Path** tab.
- **Notice:** the goal is marked **AI** again. Redis is still required and the removed skill is still gone,
  because asking again for the same goal keeps what Sam set by hand. On the path, the finished step is
  still done and steps that stayed on it keep their tailoring.
- **Say:** "The LLM proposes, the service decides. Without the LLM you still get a path."

Only setting the *same* goal again keeps these edits. A different kind, title or description starts from
its own requirements, so do not touch the form before clicking **Set goal**. A step that came back or is
new has standard guidance until **Tailor the next … with AI** is clicked; do not claim that the whole path
is tailored.

## Variant B: without a credential

Follow variant A from 0:00 to 2:05 with the same inputs. Nothing waits for an LLM. These things look
different:

| Time | What the viewer sees instead |
|---|---|
| 0:25 Goal | The goal is marked **Rules**. The notice "Rules answered instead of the AI" says that the AI service is not configured |
| 0:50 Gap | Skills say "Chosen by rules", with a reason such as "Named in your goal". Remove Microservices |
| 1:10 Path | The path is there at once and stays as it is: every step is marked **Standard**, and the notice "Standard guidance instead of the AI" appears above it. The line above the steps ends with "The AI is off, so it cannot tailor them", and there is no button to tailor |
| 1:40 Progress | The same as in variant A |

Skip the outage and the recovery: with the AI off there is no call that could fail. Close with this:

### 2:05 to 2:25 The fallback

- **Do:** scroll up to the goal's notice and the **AI off** bar.
- **Say:** "All of this ran without an LLM. The service says so wherever rules answered. With a Claude
  credential, the AI interprets the goal and tailors the steps, and this is what you fall back to when it
  fails."

## If something goes wrong in variant A

- **The bar shows "AI degraded".** Three calls in a row failed and the circuit breaker is open. Set the
  switch to **None**, wait 30 seconds and click **Ask the AI again**; the first call that succeeds closes
  it. The script causes only one failure, so this should not happen in a clean run.
- **The goal is marked "Rules" with the switch on "None".** The real call failed. The notice gives the
  reason; check the key first.
- **"Standard guidance instead of the AI" appears above the path.** The coach failed and the plan stands.
  Click **Ask the AI again** in that notice; if it says that the goal or skills changed while the coach was
  working, the coach's advice was left out on purpose.
- **The page was reloaded while the coach was working.** Nothing is lost: it says that the coach was
  already asked, and the tailored steps appear when they are ready.
