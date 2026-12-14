package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.skill.SkillGraph;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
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

  private final LearnerService learners;
  private final SkillGraph graph;

  LearnerController(LearnerService learners, SkillGraph graph) {
    this.learners = learners;
    this.graph = graph;
  }

  @PostMapping
  @Operation(summary = "Create a learner, optionally with the skills they already have")
  @ApiResponse(responseCode = "201", description = "Created")
  ResponseEntity<LearnerView> registerLearner(@Valid @RequestBody RegisterLearnerRequest request) {
    Learner learner =
        learners.register(request.displayName(), request.weeklyHours(), request.learnerSkills());
    URI location =
        ServletUriComponentsBuilder.fromCurrentRequestUri().path("/{id}").build(learner.id());
    return ResponseEntity.created(location).body(view(learner));
  }

  @GetMapping
  @Operation(summary = "List all learners")
  List<LearnerSummaryView> listLearners() {
    return learners.list().stream().map(LearnerSummaryView::of).toList();
  }

  @GetMapping("/{learnerId}")
  @Operation(summary = "Get a learner's profile and goal")
  LearnerView getLearner(@PathVariable UUID learnerId) {
    return view(learners.get(learnerId));
  }

  @PutMapping("/{learnerId}")
  @Operation(summary = "Change a learner's name and weekly study time")
  LearnerView updateLearner(
      @PathVariable UUID learnerId, @Valid @RequestBody UpdateLearnerRequest request) {
    return view(learners.updateProfile(learnerId, request.displayName(), request.weeklyHours()));
  }

  @DeleteMapping("/{learnerId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete a learner with their goal and path")
  void deleteLearner(@PathVariable UUID learnerId) {
    learners.delete(learnerId);
  }

  @PutMapping("/{learnerId}/skills/{skillId}")
  @Operation(
      summary = "Add a skill to the profile or change its level",
      description = "An existing learning path is replanned in the same request.")
  LearnerView rateSkill(
      @PathVariable UUID learnerId,
      @PathVariable int skillId,
      @Valid @RequestBody RateSkillRequest request) {
    return view(learners.rateSkill(learnerId, request.toLearnerSkill(skillId)));
  }

  @DeleteMapping("/{learnerId}/skills/{skillId}")
  @Operation(
      summary = "Remove a skill from the profile",
      description = "An existing learning path is replanned in the same request.")
  LearnerView forgetSkill(@PathVariable UUID learnerId, @PathVariable int skillId) {
    return view(learners.forgetSkill(learnerId, skillId));
  }

  @PutMapping("/{learnerId}/goal")
  @Operation(
      summary = "Set the goal, in free text or from a template",
      description =
          "A free-text goal is interpreted by the LLM, which may take several seconds. When the LLM "
              + "is unavailable, rules interpret the goal instead and analysis.notice says so.")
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
}
