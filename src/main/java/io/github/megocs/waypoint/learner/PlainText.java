package io.github.megocs.waypoint.learner;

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
 * Text a person could have typed: no control characters. They have no meaning in a name or a goal,
 * and PostgreSQL refuses to store one of them (NUL) at all. As usual for constraints, {@code null}
 * passes.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PlainText.Validator.class)
@interface PlainText {

  /** Whether line breaks and tabs are fine, as in text that comes from a multi-line input. */
  boolean multiline() default false;

  String message() default "must not contain control characters";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};

  final class Validator implements ConstraintValidator<PlainText, String> {

    private static final String LINE_LAYOUT = "\n\r\t";

    private boolean multiline;

    @Override
    public void initialize(PlainText constraint) {
      multiline = constraint.multiline();
    }

    @Override
    public boolean isValid(@Nullable String text, ConstraintValidatorContext context) {
      return text == null || text.chars().noneMatch(this::isRejected);
    }

    private boolean isRejected(int character) {
      return Character.isISOControl(character)
          && !(multiline && LINE_LAYOUT.indexOf(character) >= 0);
    }
  }
}
