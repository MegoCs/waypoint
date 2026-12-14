package io.github.megocs.waypoint.gap;

import io.github.megocs.waypoint.skill.LearnableLevel;
import io.github.megocs.waypoint.skill.Proficiency;
import jakarta.validation.constraints.NotNull;

record RequireSkillRequest(@NotNull @LearnableLevel Proficiency targetLevel) {}
