package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.skill.LearnableLevel;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.SkillGraph;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@Tag(name = "Learners")
class LearnerController {

  private final LearnerRegistration registration;
  private final LearnerService learners;
  private final SkillGraph graph;

  LearnerController(LearnerRegistration registration, LearnerService learners, SkillGraph graph) {
    this.registration = registration;
    this.learners = learners;
    this.graph = graph;
  }

  record RegisterLearnerRequest(
      @NotBlank @Size(max = Learner.MAX_NAME_LENGTH) @PlainText String displayName,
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
      @NotBlank @Size(max = Learner.MAX_NAME_LENGTH) @PlainText String displayName,
      @NotNull @Range(min = Learner.MIN_WEEKLY_HOURS, max = Learner.MAX_WEEKLY_HOURS)
          Integer weeklyHours) {}

  record RateSkillRequest(
      @NotNull @LearnableLevel Proficiency level,
      @Nullable @Range(min = 0, max = 60) BigDecimal yearsOfExperience) {}

  record RegisteredLearnerView(
      @Schema(
              type = "string",
              description =
                  "Opens this learner; every other request for them has to send it. Shown only here.")
          AccessKey accessKey,
      LearnerView learner) {}

  @PostMapping
  @Operation(summary = "Register a learner, optionally with their skills")
  @ApiResponse(responseCode = "201", description = "Created")
  ResponseEntity<RegisteredLearnerView> registerLearner(
      @Valid @RequestBody RegisterLearnerRequest request) {
    List<LearnerSkill> skills =
        request.skills() == null
            ? List.of()
            : request.skills().stream().map(StatedSkill::toLearnerSkill).toList();
    var registered = registration.register(request.displayName(), request.weeklyHours(), skills);
    URI location =
        ServletUriComponentsBuilder.fromCurrentRequestUri()
            .path("/{id}")
            .buildAndExpand(registered.learner().id())
            .toUri();
    return ResponseEntity.created(location)
        .body(new RegisteredLearnerView(registered.accessKey(), view(registered.learner())));
  }

  @GetMapping("/{learnerId}")
  @Operation(summary = "A learner's profile: skills, levels, experience and goal")
  LearnerView getLearner(@PathVariable UUID learnerId) {
    return view(learners.get(learnerId));
  }

  @PutMapping("/{learnerId}")
  @Operation(summary = "Change name and weekly study hours")
  LearnerView updateLearner(
      @PathVariable UUID learnerId, @Valid @RequestBody UpdateProfileRequest request) {
    return view(learners.updateProfile(learnerId, request.displayName(), request.weeklyHours()));
  }

  @DeleteMapping("/{learnerId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete a learner and their path")
  void deleteLearner(@PathVariable UUID learnerId) {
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
    Learner learner =
        switch (request) {
          case SetGoalRequest.FreeTextGoal freeText ->
              learners.setGoal(learnerId, freeText.toGoal());
          case SetGoalRequest.TemplateGoal(String templateId) ->
              learners.setGoalFromTemplate(learnerId, templateId);
        };
    return view(learner);
  }

  private LearnerView view(Learner learner) {
    return LearnerView.of(learner, graph);
  }

  private static BigDecimal years(@Nullable BigDecimal yearsOfExperience) {
    return yearsOfExperience == null ? BigDecimal.ZERO : yearsOfExperience;
  }
}
