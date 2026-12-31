package ua.com.fielden.platform.entity.validation.annotation;

import ua.com.fielden.platform.entity.validation.EntityExistsValidator;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// Indicates that an entity-typed property should be validated with [EntityExistsValidator].
///
/// The explicit use of this annotation is not possible due to automatic nature of entity exists validation that is performed
/// regardless of whether this annotation present or not.
///
@Retention(RetentionPolicy.RUNTIME)
@Target({})
public @interface EntityExists {}
