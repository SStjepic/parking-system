package rs.ac.uns.sep.team15.psp.auth;

import java.nio.charset.StandardCharsets;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class MinUtf8BytesValidator implements ConstraintValidator<MinUtf8Bytes, String> {

    private int min;

    @Override
    public void initialize(MinUtf8Bytes annotation) {
        min = annotation.value();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || value.getBytes(StandardCharsets.UTF_8).length >= min;
    }
}