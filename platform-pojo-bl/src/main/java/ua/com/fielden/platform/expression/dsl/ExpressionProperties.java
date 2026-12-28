package ua.com.fielden.platform.expression.dsl;

import org.joda.time.DateTime;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.CritOnly;
import ua.com.fielden.platform.expression.ast.visitor.TypeEnforcementVisitor;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.reflection.TitlesDescsGetter;
import ua.com.fielden.platform.types.Money;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static java.util.stream.Collectors.joining;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.isExcluded;
import static ua.com.fielden.platform.reflection.AnnotationReflector.isPropertyAnnotationPresent;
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

    private static final String MONEY_AMOUNT = "amount";

    private ExpressionProperties() {}

    /// Returns the names of properties of `owner` that can be offered to users, in alphabetical order.
    /// This excludes the types that are not supported by the language.
    ///
    static List<String> namesIn(final Class<?> owner) {
        if (Money.class.isAssignableFrom(owner)) {
            return List.of(MONEY_AMOUNT);
        }
        if (!AbstractEntity.class.isAssignableFrom(owner)) {
            return List.of();
        }
        return Finder.streamProperties(owner)
                .filter(field -> typeTitle(field).isPresent())
                .map(Field::getName)
                .filter(name -> !isExcluded(owner, name) && isQueryable(owner, name))
                .distinct()
                .sorted()
                .toList();
    }

    /// Returns the type that has the properties following `path` in a dotted name, which is `context` for an empty path.
    /// The result is empty if there is no such path, or expressions cannot refer to it.
    ///
    static Optional<Class<?>> ownerAt(final Class<?> context, final List<String> path) {
        Class<?> owner = context;
        for (final var name : path) {
            if (!exists(owner, name) || !isQueryable(owner, name)) {
                return Optional.empty();
            }
            owner = determinePropertyType(owner, name);
        }
        return Optional.of(owner);
    }

    /// Determines whether `owner` has a property that users can see.
    ///
    static boolean exists(final Class<?> owner, final String name) {
        if (Money.class.isAssignableFrom(owner)) {
            return Finder.findFieldByNameOptionally(owner, name).isPresent();
        }
        return AbstractEntity.class.isAssignableFrom(owner)
               && Finder.findFieldByNameOptionally(owner, name).isPresent()
               && !isExcluded(owner, name);
    }

    /// Determines whether queries can use an existing property, as expressions become a part of queries.
    ///
    /// Such properties are persistent or calculated.
    /// The properties of synthetic entities are yielded by their models, so any of them can be used.
    /// A common property of a union entity comes from the active entity, so it can be used if this is the case for all union members.
    /// Collections and selection criteria cannot be used regardless of the entity.
    /// This should remain aligned with the generation of query sources in EQL (`QuerySourceInfoProvider`).
    ///
    static boolean isQueryable(final Class<?> owner, final String name) {
        if (Money.class.isAssignableFrom(owner)) {
            return true;
        }
        if (isCollectional(owner, name) || isPropertyAnnotationPresent(CritOnly.class, owner, name)) {
            return false;
        }
        final var entityType = (Class<? extends AbstractEntity<?>>) owner;
        return isSyntheticEntityType(entityType)
               || isPropertyPersistent(entityType, name)
               || isPropertyCalculated(entityType, name)
               || isUnionEntityType(entityType) && streamUnionMembers((Class<? extends AbstractUnionEntity>) entityType).allMatch(member -> isQueryable(member, name));
    }

    /// Returns what the type of a property is called for users, which is empty if the language does not support this type.
    /// The supported types are determined by [TypeEnforcementVisitor].
    ///
    static Optional<String> typeTitle(final Class<?> owner, final String name) {
        return Finder.findFieldByNameOptionally(owner, name).flatMap(ExpressionProperties::typeTitle);
    }

    private static Optional<String> typeTitle(final Field field) {
        final Class<?> type = field.getType();
        if (Money.class.isAssignableFrom(type)) {
            return Optional.of("Money");
        }
        if (type == BigDecimal.class || type == double.class) {
            return Optional.of("Decimal");
        }
        if (type == Integer.class || type == int.class) {
            return Optional.of("Integer");
        }
        if (type == String.class) {
            return Optional.of("Text");
        }
        if (Date.class.isAssignableFrom(type) || type == DateTime.class) {
            return Optional.of("Date");
        }
        if (type == boolean.class || type == Boolean.class) {
            return Optional.of("Boolean");
        }
        if (AbstractEntity.class.isAssignableFrom(type)) {
            return Optional.of(TitlesDescsGetter.getEntityTitle((Class<? extends AbstractEntity<?>>) type));
        }
        return Optional.empty();
    }

    static String title(final Class<?> owner, final String name) {
        return Money.class.isAssignableFrom(owner) ? "" : TitlesDescsGetter.getTitleAndDesc(name, owner).getKey();
    }

    /// Returns the title and the description of a property as sentences, which is empty if it has neither.
    ///
    static Optional<String> description(final Class<?> owner, final String name) {
        if (Money.class.isAssignableFrom(owner)) {
            return Optional.of("The amount of money as a number.");
        }
        final var titleAndDesc = TitlesDescsGetter.getTitleAndDesc(name, owner);
        final var description = Stream.of(titleAndDesc.getKey(), titleAndDesc.getValue())
                .filter(part -> !isBlank(part))
                .distinct()
                .map(part -> part.endsWith(".") || part.endsWith("?") ? part : part + ".")
                .collect(joining(" "));
        return Optional.of(description).filter(value -> !value.isEmpty());
    }

}
