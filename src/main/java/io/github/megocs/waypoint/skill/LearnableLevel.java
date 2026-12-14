package io.github.megocs.waypoint.skill;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * A level someone can state or aim for in a request: any {@link Proficiency} except {@code NONE},
 * which only ever describes the absence of a skill. As usual for constraints, {@code null} passes;
 * combine with {@code @NotNull} where a level is mandatory.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = LearnableLevel.Validator.class)
public @interface LearnableLevel {

  String message() default "must be one of BEGINNER, INTERMEDIATE, ADVANCED, EXPERT";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};

  /** Rejects {@code NONE}. */
  final class Validator implements ConstraintValidator<LearnableLevel, Proficiency> {

    @Override
    public boolean isValid(@Nullable Proficiency level, ConstraintValidatorContext context) {
      return level != Proficiency.NONE;
    }
  }
}
