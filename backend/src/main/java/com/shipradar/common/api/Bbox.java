package com.shipradar.common.api;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;

/** minLon,minLat,maxLon,maxLat. minLon may be above maxLon: such a box crosses the 180 degree meridian (RFC 7946). */
@Constraint(validatedBy = Bbox.Validator.class)
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface Bbox {

    String message() default "must be minLon,minLat,maxLon,maxLat in degrees";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<Bbox, List<Double>> {

        @Override
        public boolean isValid(List<Double> box, ConstraintValidatorContext context) {
            return box == null || box.size() == 4 && !box.contains(null)
                    && within(box.get(0), 180) && within(box.get(2), 180)
                    && within(box.get(1), 90) && within(box.get(3), 90) && box.get(1) <= box.get(3);
        }

        /** False for NaN too. */
        private static boolean within(double value, double max) {
            return Math.abs(value) <= max;
        }
    }
}
