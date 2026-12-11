package ua.com.fielden.platform.entity.annotation.factory;

import ua.com.fielden.platform.entity.validation.annotation.EntityExists;
import ua.com.fielden.platform.utils.Lazy;

import static ua.com.fielden.platform.utils.Lazy.lazySupplier;

/// A factory for convenient instantiation of [EntityExists] annotations, which mainly should be used for dynamic property or validator creation.
///
public class EntityExistsAnnotation {

    private static final Lazy<EntityExists> annotation = lazySupplier(() -> new EntityExists() {
        @Override
        public Class<EntityExists> annotationType() {
            return EntityExists.class;
        }
    });

    public static EntityExists newInstance() {
        return annotation.get();
    }

}
