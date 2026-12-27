package io.github.vojtechjanku.overpowered.user;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * A password a player may choose: at least 8 characters, and at most 72 bytes, because BCrypt
 * takes no more. Bytes, not characters: a letter with an accent is two of them.
 */
@Target({FIELD, PARAMETER})
@Retention(RUNTIME)
@Constraint(validatedBy = NewPassword.Check.class)
@interface NewPassword {

    String message() default "8 to 72 characters";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Check implements ConstraintValidator<NewPassword, String> {

        @Override
        public boolean isValid(String password, ConstraintValidatorContext context) {
            return password != null && !password.isBlank() && password.length() >= 8
                    && password.getBytes(StandardCharsets.UTF_8).length <= 72;
        }
    }
}
