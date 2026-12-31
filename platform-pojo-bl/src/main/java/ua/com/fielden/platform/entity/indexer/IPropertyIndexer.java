package ua.com.fielden.platform.entity.indexer;

import jakarta.annotation.Nullable;
import ua.com.fielden.platform.entity.AbstractEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

/// A contract for indexers that build [PropertyIndex]es to be used for accessing (reading/writing) entity properties.
///
public interface IPropertyIndexer {

    PropertyIndex indexFor(Class<? extends AbstractEntity<?>> entityType);

    interface PropertyIndex {

        /// Returns a [MethodHandle] that reads the field of the specified property directly, rather than invoking its getter.
        /// For a common property of a union entity, it reads the field of the property in the active union member.
        /// If the property does not exist, `null` is returned.
        ///
        @Nullable MethodHandle getter(String prop);

        /// Returns a [MethodHandle] that invokes the setter of the specified property.
        /// For a common property of a union entity, it invokes the setter of the property in the active union member.
        /// If the property does not exist, `null` is returned.
        ///
        @Nullable MethodHandle setter(String prop);

        /// Returns a [VarHandle] for the specified property.
        /// If the property does not exist or a [VarHandle] is not applicable to it, `null` is returned.
        ///
        /// [VarHandle]s are applicable to all properties except common properties of union types.
        ///
        @Nullable VarHandle varHandle(String prop);

    }

}
