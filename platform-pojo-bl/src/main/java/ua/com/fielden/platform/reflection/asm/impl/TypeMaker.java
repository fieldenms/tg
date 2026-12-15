package ua.com.fielden.platform.reflection.asm.impl;

import jakarta.annotation.Nullable;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.description.modifier.Ownership;
import net.bytebuddy.description.modifier.ParameterManifestation;
import net.bytebuddy.description.modifier.Visibility;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.dynamic.DynamicType.Builder.MethodDefinition;
import net.bytebuddy.dynamic.DynamicType.Builder.MethodDefinition.ReceiverTypeDefinition;
import net.bytebuddy.dynamic.TargetType;
import net.bytebuddy.dynamic.loading.InjectionClassLoader;
import net.bytebuddy.dynamic.scaffold.MethodGraph;
import net.bytebuddy.dynamic.scaffold.subclass.ConstructorStrategy;
import net.bytebuddy.implementation.*;
import net.bytebuddy.implementation.bytecode.assign.Assigner;
import net.bytebuddy.matcher.ElementMatchers;
import net.bytebuddy.pool.TypePool;
import org.apache.commons.lang3.StringUtils;
import ua.com.fielden.platform.entity.Accessor;
import ua.com.fielden.platform.entity.Mutator;
import ua.com.fielden.platform.entity.annotation.Generated;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.factory.ObservableAnnotation;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.reflection.asm.annotation.GeneratedAnnotation;
import ua.com.fielden.platform.reflection.asm.api.NewProperty;
import ua.com.fielden.platform.reflection.asm.exceptions.CollectionalPropertyInitializationException;
import ua.com.fielden.platform.reflection.asm.exceptions.TypeMakerException;
import ua.com.fielden.platform.reflection.exceptions.ReflectionException;
import ua.com.fielden.platform.types.tuples.T2;

import java.lang.annotation.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.lang.String.format;
import static java.util.stream.Collectors.toCollection;
import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNotNullArgument;
import static ua.com.fielden.platform.reflection.asm.impl.DynamicTypeNamingService.nextTypeName;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.linkedSetOf;

/// This class provides an API for modifying types at runtime by means of bytecode manipulation.
///
/// The API's entry point is [DynamicEntityClassLoader#startModification], which may be followed by specific modifications,
/// and should end with [#endModification()].
///
/// ### Implicit modifications
///
/// - Generated types will declare static method [#GET_ORIG_TYPE_METHOD_NAME] for accessing the original type,
///   unless the original type itself is a generated type, in which case the said method will be inherited.
/// - If a generated type's name is not explicitly specified with [#modifyTypeName], a unique name is generated,
///   prefixed by the original type's name.
/// - A generated type will declare static fields for storing property initialisers.
///   Collectional properties have them (see _Initialisation of collectional properties_), and those with custom initialisers ([NewProperty#setValueSupplier]).
///   The generated type assigns those static fields by calling [TypeMaker#getPropertyInitialiser].
///   This is guaranteed to happen before [#endModification] returns.
///
/// ### Initialisation of collectional properties
///
/// A collectional property ([NewProperty#isCollectional()]) without a custom initialiser is initialised with an empty collection.
/// Each instance of the generated type gets its own collection, which its constructor creates.
/// The collection depends on the property type:
///
/// - [Collection] and [List] -- [ArrayList].
/// - [Set] -- [HashSet].
/// - Any other type -- an instance created with the public no-arg constructor of that type.
///   The type must be concrete and have such a constructor; otherwise, adding or modifying the property fails.
///   If the constructor fails, so does the instantiation of the generated type.
///
/// Both failures are reported with [CollectionalPropertyInitializationException].
///
/// ### Using the API
///
/// - Certain classes, such as those that are a part of the Java platform, cannot be modified.
///   For details refer to the implementation of [#skipAdaptation(String)].
///
/// @param <T> The original type, on which the modified type is based on.
///
public class TypeMaker<T> {

    private static final Generated GENERATED_ANNOTATION = GeneratedAnnotation.newInstance();
    private static final String CURRENT_BUILDER_IS_NOT_SPECIFIED = "Current builder is not specified.";
    public static final String GET_ORIG_TYPE_METHOD_NAME = "_GET_ORIG_TYPE_METHOD_";
    public static final String
            ERR_NO_CONSTRUCTOR_FOR_COLLECTIONAL_TYPE = "Missing a public no-arg constructor for collectional type [%s].",
            ERR_COLLECTIONAL_TYPE_MUST_BE_CONCRETE = "The type of a collectional property must be concrete. Type [%s] is abstract.",
            ERR_COLLECTIONAL_PROP_INITIALISER = "Failed to create an initialiser for collectional property [%s : %s].",
            ERR_COLLECTIONAL_PROP_INSTANTIATION = "Failed to instantiate collectional property [%s : %s].";
    private static final String ERR_JAVA_SYSTEM_CLASS_SHOULD_NOT_BE_ENHANCED = "Java system class [%s] should not be enhanced.";

    private final DynamicEntityClassLoader cl;
    private final Class<T> origType;
    private DynamicType.Builder<T> builder;
    private String modifiedName;

    /**
     * Enables lazy access to all (declared + inherited) properties of the original type.
     */
    private final Set<String> origTypeProperties;
    /**
     * Holds mappings of the form: {@code property name -> initialized value supplier}.
     */
    private final Map<String, Supplier<?>> propertyInitializers = new HashMap<>();
    /**
     * Storage for both added and modified properties.
     * <p>
     * Form: {@code { name = (property, type) }}
     * <p>
     * Type is stored to avoid recomputation (see {@link NewProperty#genericType()}).
     */
    private final Map<String, T2<NewProperty<?>, Type>> addedProperties = new LinkedHashMap<>();

    protected TypeMaker(final DynamicEntityClassLoader loader, final Class<T> origType) {
        requireNotNullArgument(loader, "loader");
        requireNotNullArgument(origType, "origType");
        this.cl = loader;
        if (skipAdaptation(origType.getName())) {
            throw new TypeMakerException(ERR_JAVA_SYSTEM_CLASS_SHOULD_NOT_BE_ENHANCED.formatted(origType.getName()));
        }
        this.origType = origType;
        this.origTypeProperties = Finder.streamProperties(origType, IsProperty.class)
                                        .map(Field::getName)
                                        .collect(toCollection(LinkedHashSet::new));
    }

    /**
     * Initiates adaptation of the specified {@code origType}. This could be either dynamic or static type (created manually by developer).
     */
    public TypeMaker<T> startModification() {
        // no need for looking up the specified type in cache,
        // which was useful before, since ASM operates on byte[] directly

        builder = new ByteBuddy()
                // By JVM rules 2 methods are considered different if their parameter and return types are different
                // in contrast to Java rules, where only parameter types are considered (default choice of ByteBuddy instances).
                // JVM rules enable us to generate methods with modified return type, while avoiding implicit generation
                // of bridge methods by Java compiler. This is the case for generation of subclasses.
                .with(MethodGraph.Compiler.Default.forJVMHierarchy())
                .subclass(origType, 
                          // do not implicitly define any constructors, since this is done manually later
                          ConstructorStrategy.Default.NO_CONSTRUCTORS)
                // grab all declared class-level annotations
                .annotateType(origType.getDeclaredAnnotations());

        return this;
    }

    /**
     * Enhances currently modified type by adding the specified properties. 
     * If any of the specified properties conflicts with an existing one (e.i., has the same name), then it is ignored.
     * <p>
     * Added properties are annotated with {@link Generated}.
     *
     * @param properties to be added
     * @return this instance to continue building
     */
    public TypeMaker<T> addProperties(final Set<NewProperty> properties) {
        if (builder == null) {
            throw new TypeMakerException(CURRENT_BUILDER_IS_NOT_SPECIFIED);
        }

        if (properties == null || properties.isEmpty()) {
            return this;
        }

        properties.stream()
        .filter(prop -> !addedProperties.containsKey(prop.getName()) && 
                        !origTypeProperties.contains(prop.getName())) 
        .forEach(this::addProperty);

        return this;
    }

    /**
     * Enhances currently modified type by adding the specified properties. 
     * If any of the specified properties conflicts with an existing one (e.g. has the same name), then it is discarded.
     * If {@code properties} contains duplicates, then they are discarded to obtain only distinct properties.
     * <p>
     * Added properties are additionally annotated with {@link Generated}.
     *
     * @param properties properties to be added
     * @return this instance to continue building
     */
    public TypeMaker<T> addProperties(final NewProperty... properties) {
        return addProperties(linkedSetOf(properties));
    }

    private void addProperty(final NewProperty<?> prop) {
        final Type genericType = prop.genericType();
        builder = builder.defineField(prop.getName(), genericType, Visibility.PRIVATE)
                // annotations
                .annotateField(prop.getAnnotations())
                // annotation @Generated might already be present
                .annotateField(prop.containsAnnotationDescriptorFor(GENERATED_ANNOTATION.annotationType()) 
                               ? List.of()
                               : List.of(GENERATED_ANNOTATION));

        if (prop.isInitialised()) {
            // it is guaranteed at this point that `prop` hasn't been put into the map previously
            // since properties with duplicate names are not allowed
            propertyInitializers.put(prop.getName(), prop.getValueSupplier());
        }
        else if (prop.isCollectional()) { // automatically initialize collectional properties
            try {
                propertyInitializers.put(prop.getName(), collectionalInitValueSupplier(prop.getName(), prop.getRawType()));
            } catch (final Exception ex) {
                throw new CollectionalPropertyInitializationException(ERR_COLLECTIONAL_PROP_INITIALISER.formatted(prop.getName(), prop.getRawType().getName()), ex);
            }
        }

        addAccessor(prop.getName(), genericType);
        // delay addSetter(...) to .endModification() stage

        addedProperties.put(prop.getName(), t2(prop, genericType));
    }

    /// Returns a fitting value supplier to initialise an instance of collectional type `rawType`.
    ///
    private static Supplier<Object> collectionalInitValueSupplier(final String prop, final Class<?> rawType) {
        if (rawType == Collection.class || rawType == List.class) {
            return ArrayList::new;
        }
        else if (rawType == Set.class) {
            return HashSet::new;
        }
        else {
            if (Modifier.isAbstract(rawType.getModifiers())) {
                throw new TypeMakerException(ERR_COLLECTIONAL_TYPE_MUST_BE_CONCRETE.formatted(rawType.getName()));
            }

            final Constructor<?> ctor;
            try {
                ctor = rawType.getConstructor();
            } catch (final NoSuchMethodException _) {
                throw new TypeMakerException(ERR_NO_CONSTRUCTOR_FOR_COLLECTIONAL_TYPE.formatted(rawType.getName()));
            }
            return () -> {
                try {
                    return ctor.newInstance();
                } catch (final Exception ex) {
                    throw new CollectionalPropertyInitializationException(ERR_COLLECTIONAL_PROP_INSTANTIATION.formatted(prop, rawType.getName()), ex);
                }
            };
        }
    }

    private void addAccessor(final String propName, final Type propType) {
        final String prefix = propType.equals(Boolean.class) || propType.equals(boolean.class) ? Accessor.IS.startsWith : Accessor.GET.startsWith;
        builder = builder.defineMethod(prefix + StringUtils.capitalize(propName), propType, Visibility.PUBLIC)
                         .intercept(FieldAccessor.ofField(propName));
    }

    private void addSetter(final String propName, final Type propType, final boolean collectional) {
        final var building = builder.defineMethod(Mutator.SETTER.startsWith + StringUtils.capitalize(propName), TargetType.DESCRIPTION, Visibility.PUBLIC)
                                    .withParameter(propType, propName, ParameterManifestation.FINAL);

        final ReceiverTypeDefinition<T> building1;
        if (collectional) {
            // collectional setters are implemented as:
            /*
             this.${propName}.clear();
             this.${propName}.addAll(${arg});
             return this;
             */
            building1 = building.intercept(MethodCall.invoke(Methods.Collection_clear).onField(propName)
                                           .andThen(MethodCall.invoke(Methods.Collection_addAll).onField(propName).withArgument(0))
                                           .andThen(FixedValue.self()));
        }
        else {
            // regular setters:
            /*
             this.${propName} = ${arg};
             return this;
             */
            building1 = building.intercept(FieldAccessor.ofField(propName).setsArgumentAt(0).andThen(FixedValue.self()));
        }

        builder = building1.annotateMethod(ObservableAnnotation.newInstance());
    }

    /**
     * Adds the specified class level annotation to the class. Existing annotations are not replaced.
     * <p>
     * It is important that these annotation have their target specified as <code>TYPE</code> and retention as <code>RUNTIME</code>. 
     * Otherwise, a runtime exception is thrown.
     *
     * @param annotations
     * @return this instance to continue building
     */
    public TypeMaker<T> addClassAnnotations(final Annotation... annotations) {
        if (builder == null) {
            throw new TypeMakerException(CURRENT_BUILDER_IS_NOT_SPECIFIED);
        }

        if (annotations == null || annotations.length == 0) {
            return this;
        }

        final HashSet<String> existingAnnotationNames = Arrays.stream(origType.getDeclaredAnnotations())
                .map(annot -> annot.annotationType().getName())
                .collect(Collectors.toCollection(() -> new HashSet<String>()));
        final List<Annotation> annotationsToAdd = Arrays.stream(annotations)
                .filter(annot -> !existingAnnotationNames.contains(annot.annotationType().getName()))
                .toList();

        // let's validate provided annotations
        annotationsToAdd.forEach(annot -> {
            // check retention policy
            final Retention retention = annot.annotationType().getAnnotation(Retention.class);
            if (retention == null || retention.value() != RetentionPolicy.RUNTIME) {
                throw new TypeMakerException("The provided annotation %s should have runtime retention policy.".formatted(annot.annotationType().getSimpleName()));
            }

            // check target
            final Target target = annot.annotationType().getAnnotation(Target.class);
            if (target == null || !Arrays.stream(target.value()).anyMatch(t -> t == ElementType.TYPE)) {
                throw new TypeMakerException("The provided annotation %s should have 'type' target.".formatted(annot.annotationType().getSimpleName()));
            }          
        });

        // proceed with type construction
        builder = builder.annotateType(annotationsToAdd);
        return this;
    }

    /**
     * Modifies type's name with the specified {@code newTypeName}. 
     * 
     * @param newTypeName - must be fully-qualified in a binary format (e.g., {@code foo.Bar}).
     * @return
     */
    public TypeMaker<T> modifyTypeName(final String newTypeName) {
        if (StringUtils.isBlank(newTypeName)) {
            throw new TypeMakerException("New type name cannot be blank.");
        }
        modifiedName = newTypeName;
        return this;
    }

    /**
     * Enhances currently modified type by modifying properties that exist in its original type.
     * <p>
     * If {@code propertyReplacements} contains multiple properties with the same name, then only one of these will be considered.
     * <p>
     * Modifying a property with the same name in multiple sequential calls is illegal. That is, a property can be modified only once.
     * Modifying a property that previously added with {@link #addProperties(Set)} is also illegal for the same reasons.
     *
     * @param propertyReplacements
     * @return this instance to continue building
     */
    public TypeMaker<T> modifyProperties(final Set<NewProperty<?>> propertyReplacements) throws IllegalArgumentException {
        if (builder == null) {
            throw new TypeMakerException(CURRENT_BUILDER_IS_NOT_SPECIFIED);
        }

        if (propertyReplacements == null || propertyReplacements.isEmpty()) {
            return this;
        }

        // modifying a property that doesn't exist in the original type's hierarchy is illegal
        final Optional<NewProperty<?>> nonExistentNp = propertyReplacements.stream()
                .filter(prop -> !origTypeProperties.contains(prop.getName()))
                .findAny();
        if (nonExistentNp.isPresent()) {
            throw new TypeMakerException("Unable to modify property [%s] that does not belong to the original type.".formatted(nonExistentNp.get().getName()));
        }

        // modifying the same property multiple times is illegal
        final NewProperty<?> illegalNp = propertyReplacements.stream()
            .filter(prop -> addedProperties.containsKey(prop.getName()))
            .findAny().orElse(null);
        if (illegalNp != null) {
            throw new TypeMakerException("Property [%s] was already added or modified for this type.".formatted(illegalNp.toString(true)));
        }

        propertyReplacements.stream().forEach(this::addProperty);

        return this;
    }

    /**
     * Enhances currently modified type by modifying existing properties with the specified ones.
     * The same rules apply as for {@link #addProperties(Set)}.
     *
     * @param propertyReplacements
     * @return this instance to continue building
     */
    public TypeMaker<T> modifyProperties(final NewProperty<?>... propertyReplacements) {
        return modifyProperties(linkedSetOf(propertyReplacements));
    }

    /**
     * Generates code to capture the original type, which is provided via <code>type</code>.
     * @param type - the type to be recorded
     */
    private void recordOrigType(final Class<?> type) {
        builder = builder.defineMethod(GET_ORIG_TYPE_METHOD_NAME, type.getClass(), Visibility.PUBLIC, Ownership.STATIC)
                .intercept(FixedValue.value(type));
    }

    private void generateConstructors() {
        // Static Supplier fields for property initialisers
        propertyInitializers.forEach((prop, _) -> {
            builder = builder.defineField(initialiserFieldName(prop), Supplier.class, Modifier.PRIVATE | Modifier.STATIC | Modifier.FINAL);
        });

        // Static initialiser for the Supplier fields
        if (!propertyInitializers.isEmpty()) {
            builder = builder
                    .invokable(ElementMatchers.isTypeInitializer())
                    .intercept(compose(propertyInitializers.keySet().stream()
                                               .map(prop -> MethodCall.invoke(Methods.TypeMaker_getPropertyInitialiser)
                                                       .withOwnType()
                                                       .with(prop)
                                                       .setsField(ElementMatchers.named(initialiserFieldName(prop))))));
        }

        // Initialisation of property fields from the static Supplier fields
        final @Nullable var propsInitImpl = propertyInitializers.isEmpty()
                ? null
                : compose(propertyInitializers.keySet().stream()
                                  .map(prop -> MethodCall.invoke(Methods.Supplier_get)
                                          .onField(initialiserFieldName(prop))
                                          .setsField(ElementMatchers.named(prop))
                                          // Instruct ByteBuddy to cast the result of Supplier.get to the field's type.
                                          .withAssigner(Assigner.DEFAULT, Assigner.Typing.DYNAMIC)));
        final var ctorImpl = propsInitImpl == null ? SuperMethodCall.INSTANCE : SuperMethodCall.INSTANCE.andThen(propsInitImpl);

        final List<Constructor<?>> visibleConstructors = Arrays.stream(origType.getDeclaredConstructors())
                .filter(constr -> !Modifier.isPrivate(constr.getModifiers()))
                .toList();

        for (final Constructor<?> origConstr: visibleConstructors) {
            // manually define a constructor to imitate the original type's constructor
            MethodDefinition<T> methodBuilder = builder.defineConstructor(origConstr.getModifiers())
                    .withParameters(origConstr.getGenericParameterTypes())
                    .throwing(origConstr.getGenericExceptionTypes())
                    .intercept(ctorImpl)
                    // constructor-level annotations
                    .annotateMethod(origConstr.getDeclaredAnnotations());

            // constructor parameter-level annotations
            final Annotation[][] paramAnnotations = origConstr.getParameterAnnotations();
            for (int i = 0; i < paramAnnotations.length; i++) {
                final Annotation[] annotations = paramAnnotations[i];
                if (annotations.length > 0) {
                    methodBuilder = methodBuilder.annotateParameter(i, annotations);
                }
            }

            builder = methodBuilder;
        }
    }

    /// Finalises type modification and loads the resulting class.
    ///
    /// If the type name wasn't modified prior to this stage, then a unique name will be assigned using [DynamicTypeNamingService].
    ///
    /// If the class loader has already defined a class with such a name, the existing class is returned.
    ///
    /// Type generation is _thread-safe_: two threads generating the same type (same class loader and name) will get the same class.
    /// (Not to be confused with thread safety of [TypeMaker] instances, which are not thread-safe.)
    ///
    /// @return  a new class with specified modifications, or an existing class if the class loader has defined it already
    ///
    public Class<? extends T> endModification() {
        if (builder == null) {
            throw new TypeMakerException(CURRENT_BUILDER_IS_NOT_SPECIFIED);
        }
        if (modifiedName == null) {
            modifyTypeName(nextTypeName(origType.getName()));
        }

        final Class<? extends T> loadedType;
        synchronized (cl.getClassLoadingLock(modifiedName)) {
            final var maybeClass = cl.findDefinedClass(modifiedName);
            if (maybeClass.isPresent()) {
                return (Class<? extends T>) maybeClass.get();
            }

            builder = builder.name(modifiedName);

            if (!DynamicEntityClassLoader.isGenerated(origType)) {
                recordOrigType(origType);
            }

            generateConstructors();
            addedProperties.values().forEach(propAndType -> addSetter(propAndType._1.getName(), propAndType._2, propAndType._1.isCollectional()));

            try {
                propertyInitializers.forEach((prop, init) -> globalPropertyInitialisers.put(new PropKey(cl, modifiedName, prop), init));

                loadedType = builder.make(TypePool.ClassLoading.of(origType.getClassLoader()))
                        .load(cl, InjectionClassLoader.Strategy.INSTANCE)
                        .getLoaded();

                // Initialise the class to execute the static initialiser
                try {
                    Class.forName(loadedType.getName(), true, loadedType.getClassLoader());
                } catch (final ClassNotFoundException e) {
                    // Should never happen
                    throw new TypeMakerException("Type [%s] was not found in class loader [%s].".formatted(loadedType.getName(), loadedType.getClassLoader()), e);
                }
            } finally {
                propertyInitializers.keySet().forEach(prop -> globalPropertyInitialisers.remove(new PropKey(cl, modifiedName, prop)));
            }
        }
        return loadedType;
    }

    private boolean skipAdaptation(final String name) {
        return name.startsWith("java.");
    }

    private static String initialiserFieldName(final String prop) {
        return "$$%s_init".formatted(prop);
    }

    private static Implementation.Composable compose(final Stream<Implementation.Composable> impls) {
        return impls.reduce(Implementation.Composable::andThen).orElseThrow();
    }

    /// Returns an initialiser for the specified property.
    ///
    /// This method should be called only from generated types.
    ///
    public static Supplier<?> getPropertyInitialiser(final Class<?> klass, final String property) {
        final var supplier = globalPropertyInitialisers.get(new PropKey(klass, property));
        if (supplier == null) {
            throw new TypeMakerException(format("Missing recorded initialiser for [%s.%s] (class loader: %s).",
                                                klass.getName(), property, klass.getClassLoader()));
        }
        return supplier;
    }

    /// Property initialisers waiting to be assigned to static fields of generated types.
    private static final Map<PropKey, Supplier<?>> globalPropertyInitialisers = new ConcurrentHashMap<>();

    private record PropKey(ClassLoader classLoader, String typeName, String property) {
        PropKey(Class<?> klass, String property) {
            this(klass.getClassLoader(), klass.getName(), property);
        }
    }

    /// A collection of shared [Method] instances to identify methods for ByteBuddy.
    ///
    private static final class Methods {
        private static final Method Supplier_get, TypeMaker_getPropertyInitialiser, Collection_clear, Collection_addAll;
        static {
            try {
                Supplier_get = Supplier.class.getMethod("get");
                TypeMaker_getPropertyInitialiser = TypeMaker.class.getMethod("getPropertyInitialiser", Class.class, String.class);
                Collection_clear = Collection.class.getMethod("clear");
                Collection_addAll = Collection.class.getMethod("addAll", Collection.class);
            } catch (final NoSuchMethodException e) {
                throw new ReflectionException(e);
            }
        }
    }

}
