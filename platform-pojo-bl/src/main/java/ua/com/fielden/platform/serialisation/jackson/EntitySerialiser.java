package ua.com.fielden.platform.serialisation.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Nullable;
import ua.com.fielden.platform.entity.*;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.entity.exceptions.EntityDefinitionException;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.meta.PropertyDescriptor;
import ua.com.fielden.platform.entity.proxy.IIdOnlyProxiedEntityTypeCache;
import ua.com.fielden.platform.reflection.AnnotationReflector;
import ua.com.fielden.platform.reflection.Reflector;
import ua.com.fielden.platform.reflection.TitlesDescsGetter;
import ua.com.fielden.platform.serialisation.api.ISerialisationTypeEncoder;
import ua.com.fielden.platform.serialisation.api.impl.TgJackson;
import ua.com.fielden.platform.serialisation.jackson.deserialisers.EntityJsonDeserialiser;
import ua.com.fielden.platform.serialisation.jackson.serialisers.EntityJsonSerialiser;
import ua.com.fielden.platform.utils.EntityUtils;
import ua.com.fielden.platform.utils.Pair;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static java.lang.Boolean.TRUE;
import static java.lang.reflect.Modifier.isAbstract;
import static java.lang.reflect.Modifier.isInterface;
import static java.util.stream.Collectors.toList;
import static ua.com.fielden.platform.audit.AuditUtils.isAudited;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.isShortCollection;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.shortCollectionKey;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.AbstractUnionEntity.commonProperties;
import static ua.com.fielden.platform.entity.AbstractUnionEntity.unionProperties;
import static ua.com.fielden.platform.entity.exceptions.EntityDefinitionException.INVISIBLE_IDENTIFYING_PROPERTY_MSG;
import static ua.com.fielden.platform.entity.factory.EntityFactory.newPlainEntity;
import static ua.com.fielden.platform.reflection.AnnotationReflector.*;
import static ua.com.fielden.platform.reflection.Finder.*;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.stripIfNeeded;
import static ua.com.fielden.platform.reflection.TitlesDescsGetter.getTitleAndDesc;
import static ua.com.fielden.platform.serialisation.jackson.DefaultValueContract.*;
import static ua.com.fielden.platform.utils.CollectionUtil.concatList;
import static ua.com.fielden.platform.utils.EntityUtils.*;

/// Serialises / deserialises entities.
///
public class EntitySerialiser<T extends AbstractEntity<?>> {

    public static final String ENTITY_JACKSON_REFERENCES = "entity-references";
    public static final String ID_ONLY_PROXY_PREFIX = "_______id_only_proxy_______";

    private final EntityType entityTypeInfo;

    /// @param type  entity type
    ///
    public EntitySerialiser(
            final Class<T> type,
            final TgJacksonModule module,
            final ObjectMapper mapper,
            final EntityFactory factory,
            final EntityTypeInfoGetter entityTypeInfoGetter,
            final ISerialisationTypeEncoder serialisationTypeEncoder,
            final IIdOnlyProxiedEntityTypeCache idOnlyProxiedEntityTypeCache)
    {
        this(type, module, mapper, factory, entityTypeInfoGetter, false, serialisationTypeEncoder, idOnlyProxiedEntityTypeCache, false);
    }

    /// @param type  entity type
    /// @param excludeNulls  indicates whether `null` property values should be fully disregarded during serialisation into JSON
    /// @param propertyDescriptorType  `true` to create [EntitySerialiser] for the [PropertyDescriptor] type
    ///
    public EntitySerialiser(
            final Class<T> type,
            final TgJacksonModule module,
            final ObjectMapper mapper,
            final EntityFactory factory,
            final EntityTypeInfoGetter entityTypeInfoGetter,
            final boolean excludeNulls,
            final ISerialisationTypeEncoder serialisationTypeEncoder,
            final IIdOnlyProxiedEntityTypeCache idOnlyProxiedEntityTypeCache,
            final boolean propertyDescriptorType)
    {
        assertIdentifyingPropertiesAreNotInvisible(type);
        final var properties = createCachedProperties(type);
        this.entityTypeInfo = createEntityTypeInfo(type, properties, entityTypeInfoGetter);
        final var serialiser = new EntityJsonSerialiser<T>(type, properties, this.entityTypeInfo, excludeNulls, propertyDescriptorType);
        final var deserialiser = new EntityJsonDeserialiser<T>(mapper, factory, type, properties, serialisationTypeEncoder, idOnlyProxiedEntityTypeCache, propertyDescriptorType);
        module.addSerializer(type, serialiser);
        module.addDeserializer(type, deserialiser);
    }

    /// Ensures that none of the properties that identify an entity of `type` is invisible: property `key`, the composite key members, and the union properties of a union entity.
    ///
    /// An entity is identified to clients by these properties, and an entity that returns from a client is recognised by them on the server.
    /// So a type whose instances are serialised without a part of what identifies them is rejected here, when a serialiser is created:
    /// for the entity types of an application when it starts, and for a type generated at runtime when it is registered ([TgJackson#registerNewEntityType]).
    /// This happens once per entity type, hence it does not depend on the mode of model verification ([AbstractEntity#isStrictModelVerification]),
    /// which relaxes the verification of every instantiated entity.
    ///
    private static void assertIdentifyingPropertiesAreNotInvisible(final Class<? extends AbstractEntity<?>> type) {
        Stream.concat(streamRealProperties(type), Stream.of(getFieldByName(type, KEY)))
                .filter(AnnotationReflector::isInvisibleIdentifyingProperty)
                .findFirst()
                .ifPresent(field -> {
                    throw new EntityDefinitionException(INVISIBLE_IDENTIFYING_PROPERTY_MSG.formatted(field.getName(), type.getName()));
                });
    }

    /// Returns the common properties of `unionType` that clients know: those that are not invisible in any of the union members.
    ///
    /// A client reads a common property of a union entity from its active entity.
    /// An entity has no such property for a client if its type declares the property as invisible, so the property is common to the union members for the server-side logic only.
    /// Entity centres and the Web API exclude such a property likewise (`AbstractDomainTreeRepresentation.isExcluded`).
    ///
    private static List<String> commonPropertiesForClients(final Class<? extends AbstractUnionEntity> unionType) {
        return commonProperties(unionType)
                .stream()
                .filter(commonProp -> streamUnionCommonPropertyFields(unionType, commonProp).noneMatch(AnnotationReflector::isInvisible))
                .toList();
    }

    private static <T extends AbstractEntity<?>> EntityType createEntityTypeInfo(
            final Class<T> type,
            final List<CachedProperty> properties,
            final EntityTypeInfoGetter entityTypeInfoGetter)
    {
        final EntityType entityTypeInfo = newPlainEntity(EntityType.class, 1L); // use id to have not dirty properties (reduce the amount of serialised JSON)
        entityTypeInfo.setKey(type.getName());

        // Inform the client of the type's persistence nature.
        if (isPersistentEntityType(type)) {
            entityTypeInfo.set_persistent(true);
        }

        // Inform the client of the type's persistent nature with version data.
        if (isPersistentWithVersionData(type)) {
            entityTypeInfo.set_persistentWithVersion(true);
        }

        // Inform the client of the type's audited nature.
        if (isAudited(type)) {
            entityTypeInfo.set_audited(true);
        }

        if (isContinuationData(type)) {
            entityTypeInfo.set_continuation(true);
        }

        if (ICustomisableCanLeave.class.isAssignableFrom(type)) {
            entityTypeInfo.set_isCustomisableCanLeave(true);
        }

        // Inform the client of whether value descriptions should be displayed in editors of this type.
        final boolean shouldDisplayDescription = AnnotationReflector.isAnnotationPresentForClass(DisplayDescription.class, type);
        if (!isDisplayDescDefault(shouldDisplayDescription)) {
            entityTypeInfo.set_displayDesc(shouldDisplayDescription);
        }

        if (isCompositeEntity(type)) {
            entityTypeInfo.set_compositeKeyNames(getKeyMembers(type).stream().map(Field::getName).toList());
            final String compositeKeySeparator = Reflector.getKeyMemberSeparator((Class<? extends AbstractEntity<DynamicEntityKey>>) type);
            if (!isCompositeKeySeparatorDefault(compositeKeySeparator)) {
                entityTypeInfo.set_compositeKeySeparator(compositeKeySeparator);
            }
            final var titleAndDesc = getTitleAndDesc(KEY, type);
            entityTypeInfo.set_keyTitle(titleAndDesc.getKey());
            entityTypeInfo.set_keyDesc(titleAndDesc.getValue());
        }

        final List<String> commonPropsForClients = isUnionEntityType(type) ? commonPropertiesForClients((Class<? extends AbstractUnionEntity>) type) : List.of();

        if (isUnionEntityType(type)) {
            entityTypeInfo.set_unionCommonProps(new ArrayList<>(commonPropsForClients));
            entityTypeInfo.set_unionProps(unionProperties((Class<AbstractUnionEntity>) type).stream().map(filed -> filed.getName()).collect(toList()));
            final var titleAndDesc = getTitleAndDesc(KEY, type);
            entityTypeInfo.set_keyTitle(titleAndDesc.getKey());
            entityTypeInfo.set_keyDesc(titleAndDesc.getValue());
        }
        if (AbstractFunctionalEntityToOpenCompoundMaster.class.isAssignableFrom(type)) {
            entityTypeInfo.set_compoundOpenerType(getKeyType(type).getName());
        }
        if (AbstractFunctionalEntityForCompoundMenuItem.class.isAssignableFrom(type)) {
            entityTypeInfo.set_compoundMenuItem(true);
        }
        // Only set to non-'null' value for specific types having base type.
        // 'null' values will not be serialised as a JSON properties in a type table.
        entityTypeInfo.set_baseType(maybeBaseTypeForSyntheticEntityOrSingleKeyMemberEntityType(type).map(Class::getName).orElse(null));
        final Pair<String, String> entityTitleAndDesc = TitlesDescsGetter.getEntityTitleAndDesc(type);
        if (!isEntityTitleDefault(type, entityTitleAndDesc.getKey())) {
            entityTypeInfo.set_entityTitle(entityTitleAndDesc.getKey());
        }
        if (!isEntityDescDefault(type, entityTitleAndDesc.getValue())) {
            entityTypeInfo.set_entityDesc(entityTitleAndDesc.getValue());
        }

        // Extend type information with common union properties to facilitate client-side common props meta-information recognition (e.g. property type, @DateOnly, @UpperCase etc.)
        final List<CachedProperty> propertiesWithCommonUnionProps =
                concatList(properties,
                           commonPropsForClients.stream().map(commonProp -> new CachedProperty(getFieldByName(type, commonProp), type)).toList());
        if (!propertiesWithCommonUnionProps.isEmpty()) {
            final Map<String, EntityTypeProp> props = new LinkedHashMap<>();
            for (final CachedProperty prop : propertiesWithCommonUnionProps) {
                // Non-composite keys should be persisted by identifying their actual type.
                final String name = prop.field().getName();
                final EntityTypeProp entityTypeProp = newPlainEntity(EntityTypeProp.class, 1L); // use id to have not dirty properties (reduce the amount of serialised JSON)

                final Boolean secrete = AnnotationReflector.isSecreteProperty(type, name);
                if (!isSecreteDefault(secrete)) {
                    entityTypeProp.set_secrete(secrete);
                }
                final Boolean upperCase = AnnotationReflector.isAnnotationPresentInHierarchy(UpperCase.class, type, name);
                if (!isUpperCaseDefault(upperCase)) {
                    entityTypeProp.set_upperCase(upperCase);
                }
                final Pair<String, String> titleAndDesc = getTitleAndDesc(name, type);
                entityTypeProp.set_title(titleAndDesc.getKey());
                entityTypeProp.set_desc(titleAndDesc.getValue());
                final Boolean critOnly = AnnotationReflector.isAnnotationPresentInHierarchy(CritOnly.class, type, name);
                if (!isCritOnlyDefault(critOnly)) {
                    entityTypeProp.set_critOnly(critOnly);
                }
                final Boolean resultOnly = AnnotationReflector.isAnnotationPresentInHierarchy(ResultOnly.class, type, name);
                if (!isResultOnlyDefault(resultOnly)) {
                    entityTypeProp.set_resultOnly(resultOnly);
                }
                final Boolean ignore = AnnotationReflector.isAnnotationPresentInHierarchy(Ignore.class, type, name);
                if (!isIgnoreDefault(ignore)) {
                    entityTypeProp.set_ignore(ignore);
                }
                if (isPropertyAnnotationPresent(DateOnly.class, type, name)) {
                    entityTypeProp.set_date(TRUE);
                }
                if (isPropertyAnnotationPresent(TimeOnly.class, type, name)) {
                    entityTypeProp.set_time(TRUE);
                }
                final IsProperty isPropertyAnnotation = AnnotationReflector.getPropertyAnnotation(IsProperty.class, type, name);
                if (isPropertyAnnotation != null) {
                    final Long length = Long.valueOf(isPropertyAnnotation.length());
                    if (!isLengthDefault(length)) {
                        entityTypeProp.set_length(length);
                    }
                    final Long precision = Long.valueOf(isPropertyAnnotation.precision());
                    if (!isPrecisionDefault(precision)) {
                        entityTypeProp.set_precision(precision);
                    }
                    final Long scale = Long.valueOf(isPropertyAnnotation.scale());
                    if (!isScaleDefault(scale)) {
                        entityTypeProp.set_scale(scale);
                    }
                    final boolean trailingZeros = isPropertyAnnotation.trailingZeros();
                    if (isTrailingZerosDefault(trailingZeros)) {
                        entityTypeProp.set_trailingZeros(trailingZeros);
                    }
                    final String displayAs = isPropertyAnnotation.displayAs();
                    if (!isDisplayAsDefault(displayAs)) {
                        entityTypeProp.set_displayAs(displayAs);
                    }
                }
                final String timeZone = getTimeZone(type, name);
                if (timeZone != null) {
                    entityTypeProp.set_timeZone(timeZone);
                }
                entityTypeProp.set_typeName(typeNameOf(prop));

                if (isShortCollection(type, name)) {
                    entityTypeProp.set_shortCollectionKey(shortCollectionKey(type, name));
                }

                if (isPropertyAnnotationPresent(EntityTypeCarrier.class, type, name)) {
                    entityTypeProp.set_entityTypeCarrier(TRUE);
                }

                props.put(name, entityTypeProp);
            }
            entityTypeInfo.set_props(props);
        }
        return entityTypeInfoGetter.register(entityTypeInfo);
    }

    /// Returns a [String] representation of the specified property's type if it is not null.
    /// For entity-typed properties (non-collectional), returns the full class name prefixed with `:`, and a simple class name otherwise.
    ///
    private static @Nullable String typeNameOf(final CachedProperty prop) {
        return prop.getPropertyType() == null ? null : (prop.isEntityTyped() ? ":" + prop.getPropertyType().getName() : prop.getPropertyType().getSimpleName());
    }

    public EntityType getEntityTypeInfo() {
        return entityTypeInfo;
    }

    public static <M extends AbstractEntity<?>> String newSerialisationId(final M entity, final References references, final String entityTypeName) {
        return entityTypeName + "#" + newIdWithinTheType(entity, references);
    }

    private static <M extends AbstractEntity<?>> String newIdWithinTheType(final M entity, final References references) {
        final Long newId = references.addNewId(entity.getType());
        return newId.toString();
    }

    private static final ThreadLocal<JacksonContext> contextThreadLocal = ThreadLocal.withInitial(JacksonContext::new);

    /// This predicate is true if `fieldType` is supported for [CachedProperty].
    ///
    /// Only non-abstract and non-interface types are supported.
    /// The only exception is the primitive boolean type, which is supported but has the 'abstract' modifier.
    ///
    private static boolean isFieldTypeSupported(final Class<?> fieldType) {
        final int modifiers = fieldType.getModifiers();
        return boolean.class == fieldType || !isAbstract(modifiers) && !isInterface(modifiers);
    }

    /// Creates a list of [CachedProperty] instances for `type` based on its property definitions.
    /// These are the properties that are serialised and deserialised, and that the type information for clients describes.
    ///
    /// Invisible properties ([Invisible]) are not included.
    /// Hence, their values are never serialised, values supplied for them are ignored upon deserialisation, and clients do not know of them.
    ///
    public static <T extends AbstractEntity<?>> List<CachedProperty> createCachedProperties(final Class<T> type) {
        // Real properties do not include composite `key`.
        return streamRealProperties(type)
                .filter(field -> !isInvisible(field))
                .map(field -> new CachedProperty(field, type))
                .toList();
    }

    public static final class CachedProperty {
        private final Field field;
        private Class<?> propertyType;
        private boolean entityTyped = false;

        CachedProperty(final Field field, final Class<? extends AbstractEntity<?>> entityType) {
            this.field = field;
            field.setAccessible(true);
            final Class<?> fieldType = KEY.equals(field.getName()) ? getKeyType(entityType) : stripIfNeeded(field.getType());
            if (isFieldTypeSupported(fieldType)) {
                setPropertyType(fieldType);
            }
        }

        public @Nullable Class<?> getPropertyType() {
            return propertyType;
        }

        public void setPropertyType(final Class<?> type) {
            this.propertyType = type;
            this.entityTyped = EntityUtils.isEntityType(this.propertyType);
        }

        public boolean isEntityTyped() {
            return entityTyped;
        }

        public Field field() {
            return field;
        }
    }

    /// Returns the thread local context for serialisation and deserialisation.
    ///
    public static JacksonContext getContext() {
        return contextThreadLocal.get();
    }

}
