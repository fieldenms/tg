package ua.com.fielden.platform.expression.dsl;

import org.joda.time.DateTime;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.CritOnly;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.PersistentType;
import ua.com.fielden.platform.expression.ast.visitor.TypeEnforcementVisitor;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.reflection.TitlesDescsGetter;
import ua.com.fielden.platform.types.Money;
import ua.com.fielden.platform.types.markers.*;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static java.util.stream.Collectors.joining;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.isExcluded;
import static ua.com.fielden.platform.expression.dsl.ValueKind.*;
import static ua.com.fielden.platform.reflection.AnnotationReflector.*;
import static ua.com.fielden.platform.reflection.Finder.commonPropertiesForUnion;
import static ua.com.fielden.platform.reflection.Finder.streamUnionMembers;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.determinePropertyType;
import static ua.com.fielden.platform.reflection.PropertyTypeDeterminator.isCollectional;
import static ua.com.fielden.platform.reflection.Reflector.isPropertyCalculated;
import static ua.com.fielden.platform.reflection.Reflector.isPropertyPersistent;
import static ua.com.fielden.platform.utils.EntityUtils.isSyntheticEntityType;
import static ua.com.fielden.platform.utils.EntityUtils.isUnionEntityType;

/// Properties that an expression can refer to, one level at a time.
/// These are the ones that users can see elsewhere, i.e., neither invisible nor ignored, and that queries can use.
///
final class ExpressionProperties {

    private static final String AMOUNT = "amount", TAX_AMOUNT = "taxAmount", EX_TAX_AMOUNT = "exTaxAmount", CURRENCY = "currency";

    /// Parts of [Money] that queries can use, which depend on how a property is mapped with [PersistentType].
    /// This should remain aligned with the Hibernate types that these ones stand for.
    private static final Map<Class<?>, List<String>> MONEY_PARTS = Map.of(
            ISimpleMoneyType.class, List.of(AMOUNT),
            IMoneyType.class, List.of(AMOUNT, CURRENCY),
            ISimplyMoneyWithTaxAmountType.class, List.of(AMOUNT, TAX_AMOUNT),
            IMoneyWithTaxAmountType.class, List.of(AMOUNT, TAX_AMOUNT, CURRENCY),
            ISimplyMoneyWithTaxAndExTaxAmountType.class, List.of(EX_TAX_AMOUNT, TAX_AMOUNT));

    /// The entity or money that one of the names in a dotted name belongs to.
    ///
    /// @param type      the type of an entity or [Money].
    /// @param parts     the parts of [Money] that can be used, and none for an entity.
    /// @param isNested  indicates that this is a value of a property, and not the entity that expressions refer to.
    ///
    record PropertyOwner(Class<?> type, List<String> parts, boolean isNested) {

        /// The entity that expressions refer to.
        ///
        static PropertyOwner of(final Class<?> contextType) {
            return new PropertyOwner(contextType, List.of(), false);
        }

        private static PropertyOwner valueOf(final PropertyOwner owner, final String name) {
            final var type = determinePropertyType(owner.type, name);
            return new PropertyOwner(type, isMoney(type) ? moneyParts(owner.type, name) : List.of(), true);
        }

        private static List<String> moneyParts(final Class<?> owner, final String name) {
            return Finder.findFieldByNameOptionally(owner, name)
                    .flatMap(field -> getAnnotationOptionally(field, PersistentType.class))
                    .map(annotation -> MONEY_PARTS.get(annotation.userType()))
                    .orElse(MONEY_PARTS.get(ISimpleMoneyType.class));
        }

        /// If there are several parts, queries can use each of them, but not the property itself.
        ///
        boolean hasSeveralParts() {
            return parts.size() > 1;
        }

        private boolean isMoney() {
            return isMoney(type);
        }

        private static boolean isMoney(final Class<?> type) {
            return Money.class.isAssignableFrom(type);
        }

    }

    private ExpressionProperties() {}

    /// Returns the names of properties of `owner` that can be offered to users, in alphabetical order.
    /// This excludes the types that are not supported by the language.
    ///
    static List<String> namesIn(final PropertyOwner owner) {
        if (!owner.isMoney() && !AbstractEntity.class.isAssignableFrom(owner.type)) {
            return List.of();
        }
        return Finder.streamProperties(owner.type)
                .filter(field -> typeOf(field).isPresent())
                .map(Field::getName)
                .filter(name -> exists(owner, name) && isQueryable(owner, name))
                .distinct()
                .sorted()
                .toList();
    }

    /// Returns the owner of the properties following `path` in a dotted name, which is `context` for an empty path.
    /// The result is empty if there is no such path, or expressions cannot refer to it.
    ///
    static Optional<PropertyOwner> ownerAt(final PropertyOwner context, final List<String> path) {
        var owner = context;
        for (final var name : path) {
            if (!exists(owner, name) || !isQueryable(owner, name)) {
                return Optional.empty();
            }
            owner = PropertyOwner.valueOf(owner, name);
        }
        return Optional.of(owner);
    }

    /// Determines whether `owner` has a property that users can see.
    ///
    static boolean exists(final PropertyOwner owner, final String name) {
        if (owner.isMoney()) {
            return owner.parts.contains(name);
        }
        return AbstractEntity.class.isAssignableFrom(owner.type)
               && Finder.findFieldByNameOptionally(owner.type, name).filter(field -> isAnnotationPresent(field, IsProperty.class)).isPresent()
               && !isExcluded(owner.type, name);
    }

    /// Determines whether queries can use an existing property, as expressions become a part of queries.
    ///
    /// Such properties are persistent or calculated.
    /// The properties of a synthetic entity are yielded by its models, so any of them can be used in expressions for this entity.
    /// They cannot be used if such an entity is a value of a property, as queries do not join it.
    /// A common property of a union entity comes from the active entity, so it can be used if this is the case for all union members.
    /// Collections and selection criteria cannot be used regardless of the entity.
    /// This should remain aligned with the generation of query sources in EQL (`QuerySourceInfoProvider`).
    ///
    static boolean isQueryable(final PropertyOwner owner, final String name) {
        return owner.isMoney()
               || isQueryable((Class<? extends AbstractEntity<?>>) owner.type, name)
                  && !(owner.isNested && isSyntheticEntityType((Class<? extends AbstractEntity<?>>) owner.type));
    }

    private static boolean isQueryable(final Class<? extends AbstractEntity<?>> entityType, final String name) {
        if (isCollectional(entityType, name) || isPropertyAnnotationPresent(CritOnly.class, entityType, name)) {
            return false;
        }
        if (isUnionEntityType(entityType)) {
            final var unionType = (Class<? extends AbstractUnionEntity>) entityType;
            if (commonPropertiesForUnion(unionType).contains(name)) {
                return streamUnionMembers(unionType).allMatch(member -> isQueryable(member, name));
            }
        }
        return isSyntheticEntityType(entityType) || isPropertyPersistent(entityType, name) || isPropertyCalculated(entityType, name);
    }

    /// The type of a property.
    ///
    /// @param title  what the type is called for users.
    /// @param kind   the kind of values, which several types can share, e.g., all numeric ones.
    ///
    record PropertyType(String title, ValueKind kind) {}

    /// Returns the type of a property, which is empty if the language does not support it.
    /// The supported types are determined by [TypeEnforcementVisitor].
    ///
    static Optional<PropertyType> typeOf(final PropertyOwner owner, final String name) {
        return Finder.findFieldByNameOptionally(owner.type, name).flatMap(ExpressionProperties::typeOf);
    }

    private static Optional<PropertyType> typeOf(final Field field) {
        final Class<?> type = field.getType();
        if (Money.class.isAssignableFrom(type)) {
            return Optional.of(new PropertyType("Money", NUMBER));
        }
        if (type == BigDecimal.class || type == double.class) {
            return Optional.of(new PropertyType("Decimal", NUMBER));
        }
        if (type == Integer.class || type == int.class) {
            return Optional.of(new PropertyType("Integer", NUMBER));
        }
        if (type == String.class) {
            return Optional.of(new PropertyType("Text", TEXT));
        }
        if (Date.class.isAssignableFrom(type) || type == DateTime.class) {
            return Optional.of(new PropertyType("Date", DATE));
        }
        if (type == boolean.class || type == Boolean.class) {
            return Optional.of(new PropertyType("Boolean", BOOLEAN));
        }
        if (AbstractEntity.class.isAssignableFrom(type)) {
            return Optional.of(new PropertyType(TitlesDescsGetter.getEntityTitle((Class<? extends AbstractEntity<?>>) type), ENTITY));
        }
        return Optional.empty();
    }

    static String title(final PropertyOwner owner, final String name) {
        return owner.isMoney() ? "" : TitlesDescsGetter.getTitleAndDesc(name, owner.type).getKey();
    }

    /// Returns the title and the description of a property as sentences, which is empty if it has neither.
    ///
    static Optional<String> description(final PropertyOwner owner, final String name) {
        if (owner.isMoney()) {
            return Optional.of(switch (name) {
                case TAX_AMOUNT -> "The amount of tax as a number.";
                case EX_TAX_AMOUNT -> "The amount without tax as a number.";
                default -> "The amount of money as a number.";
            });
        }
        final var titleAndDesc = TitlesDescsGetter.getTitleAndDesc(name, owner.type);
        final var description = Stream.of(titleAndDesc.getKey(), titleAndDesc.getValue())
                .filter(part -> !isBlank(part))
                .distinct()
                .map(part -> part.endsWith(".") || part.endsWith("?") ? part : part + ".")
                .collect(joining(" "));
        return Optional.of(description).filter(value -> !value.isEmpty());
    }

}
