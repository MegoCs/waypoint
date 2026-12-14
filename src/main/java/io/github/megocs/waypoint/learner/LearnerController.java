package io.github.megocs.waypoint.learner;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.skill.LearnableLevel;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.Range;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/learners")
@Tag(name = "Learners", description = "Skill profile and goal")
class LearnerController {

  private final LearnerService learners;
  private final SkillGraph graph;

  LearnerController(LearnerService learners, SkillGraph graph) {
    this.learners = learners;
    this.graph = graph;
  }

  record RegisterLearnerRequest(
      @NotBlank @Size(max = Learner.MAX_NAME_LENGTH) String displayName,
      @NotNull @Range(min = Learner.MIN_WEEKLY_HOURS, max = Learner.MAX_WEEKLY_HOURS)
          Integer weeklyHours,
      @Nullable List<@NotNull @Valid StatedSkill> skills) {}

  record StatedSkill(
      @NotNull Integer skillId,
      @NotNull @LearnableLevel Proficiency level,
      @Nullable @Range(min = 0, max = 60) BigDecimal yearsOfExperience) {

    LearnerSkill toLearnerSkill() {
      return new LearnerSkill(skillId, level, years(yearsOfExperience));
    }
  }

  record UpdateProfileRequest(
      @NotBlank @Size(max = Learner.MAX_NAME_LENGTH) String displayName,
      @NotNull @Range(min = Learner.MIN_WEEKLY_HOURS, max = Learner.MAX_WEEKLY_HOURS)
          Integer weeklyHours) {}

  record RateSkillRequest(
      @NotNull @LearnableLevel Proficiency level,
      @Nullable @Range(min = 0, max = 60) BigDecimal yearsOfExperience) {}

  /** Either a template to apply, or a goal in the learner's own words. */
  record SetGoalRequest(
      @Nullable String templateId,
      @Nullable GoalKind kind,
      @Nullable @Size(max = Goal.MAX_TITLE_LENGTH) String title,
      @Nullable @Size(max = Goal.MAX_DESCRIPTION_LENGTH) String description) {

    @JsonIgnore
    @AssertTrue(message = "provide either templateId, or both kind and title")
    boolean isGoal() {
      return usesTemplate() || (kind != null && title != null && !title.isBlank());
    }

    boolean usesTemplate() {
      return templateId != null && !templateId.isBlank();
    }
  }

  record LearnerSummaryView(
      UUID id, String displayName, @Nullable String goalTitle, java.time.Instant createdAt) {}

  @PostMapping
  @Operation(summary = "Register a learner, optionally with their skills")
  ResponseEntity<LearnerView> register(@Valid @RequestBody RegisterLearnerRequest request) {
    List<LearnerSkill> skills =
        request.skills() == null
            ? List.of()
            : request.skills().stream().map(StatedSkill::toLearnerSkill).toList();
    Learner learner = learners.register(request.displayName(), request.weeklyHours(), skills);
    URI location =
        ServletUriComponentsBuilder.fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(learner.id())
            .toUri();
    return ResponseEntity.created(location).body(view(learner));
  }

  @GetMapping
  @Operation(summary = "All learners, for picking one")
  List<LearnerSummaryView> list() {
    return learners.list().stream()
        .map(summary ->
            new LearnerSummaryView(
                summary.id(), summary.displayName(), summary.goalTitle(), summary.createdAt()))
        .toList();
  }

  @GetMapping("/{learnerId}")
  @Operation(summary = "A learner's profile: skills, levels, experience and goal")
  LearnerView get(@PathVariable UUID learnerId) {
    return view(learners.get(learnerId));
  }

  @PutMapping("/{learnerId}")
  @Operation(summary = "Change name and weekly study hours")
  LearnerView update(
      @PathVariable UUID learnerId, @Valid @RequestBody UpdateProfileRequest request) {
    return view(learners.updateProfile(learnerId, request.displayName(), request.weeklyHours()));
  }

  @DeleteMapping("/{learnerId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete a learner and their path")
  void delete(@PathVariable UUID learnerId) {
    learners.delete(learnerId);
  }

  @PutMapping("/{learnerId}/skills/{skillId}")
  @Operation(summary = "Add a skill to the profile or change its level")
  LearnerView rateSkill(
      @PathVariable UUID learnerId,
      @PathVariable int skillId,
      @Valid @RequestBody RateSkillRequest request) {
    var rating = new LearnerSkill(skillId, request.level(), years(request.yearsOfExperience()));
    return view(learners.rateSkill(learnerId, rating));
  }

  @DeleteMapping("/{learnerId}/skills/{skillId}")
  @Operation(summary = "Remove a skill from the profile")
  LearnerView forgetSkill(@PathVariable UUID learnerId, @PathVariable int skillId) {
    return view(learners.forgetSkill(learnerId, skillId));
  }

  @PutMapping("/{learnerId}/goal")
  @Operation(
      summary = "Set the goal, from free text or a template",
      description =
          "Free text is interpreted by the LLM and may take several seconds. It always succeeds:"
              + " when the LLM is unavailable, rules answer and analysis.notice says so.")
  LearnerView setGoal(@PathVariable UUID learnerId, @Valid @RequestBody SetGoalRequest request) {
    if (request.usesTemplate()) {
      return view(learners.setGoalFromTemplate(learnerId, request.templateId().strip()));
    }
    String description = request.description() == null ? "" : request.description();
    return view(
        learners.setGoal(learnerId, new Goal(request.kind(), request.title(), description)));
  }

  private LearnerView view(Learner learner) {
    return LearnerView.of(learner, graph);
  }

  private static BigDecimal years(@Nullable BigDecimal yearsOfExperience) {
    return yearsOfExperience == null ? BigDecimal.ZERO : yearsOfExperience;
  }
}
