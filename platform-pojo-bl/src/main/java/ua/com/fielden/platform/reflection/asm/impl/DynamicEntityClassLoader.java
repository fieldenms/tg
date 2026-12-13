package ua.com.fielden.platform.reflection.asm.impl;

import jakarta.annotation.Nullable;
import net.bytebuddy.dynamic.loading.InjectionClassLoader;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.entity.AbstractEntity;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static java.util.Optional.empty;
import static java.util.stream.Collectors.toMap;
import static org.apache.logging.log4j.LogManager.getLogger;

/// A class loader for dynamically constructed or modified entity types.
///
/// All created types should be loaded by the same instance as used for type modification.
///
/// The role of [InjectionClassLoader] as a parent type is to allow this class loader to be used by ByteBuddy for injecting new types.
///
/// A type is defined by this class loader itself, without consulting its parent class loaders.
/// A type name is defined at most once: a definition of a name that this class loader has already defined yields the existing type.
/// This allows the same type to be generated concurrently.
///
/// Methods that do not take a class loader use the default instance, whose parent is the system class loader.
///
/// - **2022-08-23**: `TgSystemClassLoader` is no longer used as a parent class loader.
/// - **2022-11-23**: `DynamicEntityClassLoader` is thread safe.
///
public class DynamicEntityClassLoader extends InjectionClassLoader {

    private static final Logger LOGGER = getLogger(DynamicEntityClassLoader.class);
    private static final String MSG_DEFINED_NEW_TYPE = "Defined new type [%s].";

    // Registration must precede the creation of `instance`, as the `ClassLoader` constructor determines whether an instance is parallel-capable.
    static {
        registerAsParallelCapable();
    }

    /// The default instance of [DynamicEntityClassLoader].
    private static final DynamicEntityClassLoader instance = new DynamicEntityClassLoader(ClassLoader.getSystemClassLoader());

    /// Returns the original type for the specified type (the type from which it was generated).
    /// Equivalent to [DynamicTypeUtils#getOriginalType(Class)].
    ///
    public static <T extends AbstractEntity<?>> Class<T> getOriginalType(final Class<?> type) {
        return DynamicTypeUtils.getOriginalType(type);
    }

    /// Returns the class with the specified binary name that the default instance has already defined.
    /// Equivalent to [#findDefinedClass(String)] on the default instance.
    ///
    /// @see #loadType(String)
    ///
    public static Optional<Class<?>> getCachedClass(final String name) {
        return instance.findDefinedClass(name);
    }

    /// Creates an unsealed class loader with the specified parent class loader, or with the bootstrap class loader as the parent if `parent` is null.
    ///
    public DynamicEntityClassLoader(final @Nullable ClassLoader parent) {
        super(parent, /*sealed*/ false);
    }

    /// Always returns zero.
    ///
    /// @deprecated  To be removed, as the result carries no information.
    ///
    @Deprecated(forRemoval = true)
    public static long size() {
        return 0;
    }

    @Override
    protected Map<String, Class<?>> doDefineClasses(final Map<String, byte[]> typeDefinitions) {
        return typeDefinitions.entrySet().stream()
                .collect(toMap(Map.Entry::getKey, entry -> doDefineClass(entry.getKey(), entry.getValue())));
    }

    /// Returns the class with `name` if this class loader has already defined it.
    /// Otherwise, defines it from `bytes`.
    ///
    private Class<?> doDefineClass(final String name, final byte[] bytes) {
        synchronized (getClassLoadingLock(name)) {
            final var existing = findDefinedClass(name);
            if (existing.isPresent()) {
                return existing.get();
            }
            final Class<?> klass = defineClass(name, bytes, 0, bytes.length);
            LOGGER.debug(() -> MSG_DEFINED_NEW_TYPE.formatted(klass.getSimpleName()));
            return klass;
        }
    }

    /// Returns the class with the specified binary name that this class loader has defined.
    /// The lookup neither defines nor loads a class, and never consults the parent class loaders.
    /// Unlike [#findLoadedClass(String)], excludes classes that this class loader loaded by delegation to its parent.
    /// Returns an empty optional if this class loader has not defined such a class.
    ///
    public Optional<Class<?>> findDefinedClass(final String name) {
        final Class<?> klass = findLoadedClass(name);
        return klass != null && klass.getClassLoader() == this ? Optional.of(klass) : empty();
    }

    /// Calls the default instance to load a class with the specified binary name.
    /// The lookup will delegate to the parent class loader if the class is not found in the default instance.
    ///
    /// @throws ClassNotFoundException  if the specified class was not found
    /// @see #getCachedClass(String)
    ///
    public static Class<?> loadType(final String typeName)
            throws ClassNotFoundException
    {
        return instance.loadClass(typeName);
    }

    /// Initiates modification of the given type, which can be either a dynamic or a static type (created manually by a developer).
    /// The resulting type will be loaded with the default instance.
    ///
    public static <T> TypeMaker<T> startModification(final Class<T> origType) {
        return startModification(origType, Optional.of(instance));
    }

    /// Initiates modification of the given type, which can be either a dynamic or a static type (created manually by a developer).
    /// The resulting type will be loaded with the specified class loader, which must not be [sealed][InjectionClassLoader#isSealed()].
    ///
    public static <T> TypeMaker<T> startModification(
            final Class<T> origType,
            final Optional<DynamicEntityClassLoader> classLoader)
    {
        return new TypeMaker<>(classLoader.orElse(instance), origType).startModification();
    }

    /// Produces a modified type whose fully qualified-name is `typeName` and that will be loaded with the default instance.
    /// This method is equivalent to [#modifiedClass(String, Class, Optional, Function)] with the default instance as the class loader.
    ///
    public static <T> Class<? extends T> modifiedClass(
            final String typeName,
            final Class<T> origType,
            final Function<TypeMaker<T>, TypeMaker<T>> modifyType)
    {
        return modifiedClass(typeName, origType, Optional.of(instance), modifyType);
    }

    /// Produces a modified type whose fully qualified-name is `typeName` and that will be loaded with `classLoader`, which must not be [sealed][InjectionClassLoader#isSealed()].
    /// If `classLoader` has already defined a class named `typeName`, that class is returned.
    /// Only classes defined by `classLoader` itself are considered: its parent class loaders are not consulted.
    ///
    /// The modified type is generated from `origType` using function `modifyType`.
    ///
    /// Typical usage:
    /// ```
    /// modifiedClass(newTypeName, Entity.class, typeMaker -> typeMaker.addProperties(...).modifyProperties(...).addClassAnnotations(...))
    /// ```
    ///
    /// The function need not call [TypeMaker#startModification()] and [TypeMaker#modifyTypeName] as this method will do so using `typeName`.
    ///
    @SuppressWarnings({"unchecked"})
    public static <T> Class<? extends T> modifiedClass(
            final String typeName,
            final Class<T> origType,
            final Optional<DynamicEntityClassLoader> classLoader,
            final Function<TypeMaker<T>, TypeMaker<T>> modifyType)
    {
        final var cl = classLoader.orElse(instance);
        return (Class<? extends T>) cl.findDefinedClass(typeName)
                .orElseGet(() -> modifyType.apply(new TypeMaker<>(cl, origType).startModification().modifyTypeName(typeName)).endModification());
    }

    /// Produces a modified type based on `origType` using function `modifyType`.
    /// The modified type is assigned a unique name.
    ///
    /// Typical usage:
    /// ```
    /// modifiedClass(Entity.class, typeMaker -> typeMaker.addProperties(...).modifyProperties(...).addClassAnnotations(...))
    /// ```
    ///
    /// The function need not call [TypeMaker#startModification()] as this method will do so.
    ///
    public static <T> Class<? extends T> modifiedClass(final Class<T> origType, final Function<TypeMaker<T>, TypeMaker<T>> modifyType) {
        return modifyType.apply(new TypeMaker<>(instance, origType).startModification()).endModification();
    }

    /// Determines whether `type` is a generated type.
    ///
    public static boolean isGenerated(final Class<?> type) {
        return type.getName().contains(DynamicTypeNamingService.APPENDIX);
    }

}