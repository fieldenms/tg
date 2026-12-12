package ua.com.fielden.platform.security.tokens;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.description.annotation.AnnotationDescription;
import net.bytebuddy.description.modifier.FieldManifestation;
import net.bytebuddy.description.modifier.Ownership;
import net.bytebuddy.description.modifier.Visibility;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.reflection.ClassesRetriever;
import ua.com.fielden.platform.reflection.PropertyTypeDeterminator;
import ua.com.fielden.platform.reflection.TitlesDescsGetter;
import ua.com.fielden.platform.security.ISecurityToken;

import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.lang.String.format;
import static java.util.function.Predicate.not;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;

final class SecurityTokenGenerator implements ISecurityTokenGenerator {

    @Override
    public Class<? extends ISecurityToken> generateToken(
            final Class<? extends AbstractEntity<?>> entityType,
            final Template template,
            final Optional<String> maybePkgName,
            final Optional<Class<? extends ISecurityToken>> maybeParentType)
    {
        final var baseType = PropertyTypeDeterminator.baseEntityType(entityType);
        final var entityTitleAndDesc = TitlesDescsGetter.getEntityTitleAndDesc(baseType);
        return generateToken(baseType,
                             template.forClassName().formatted(entityType.getSimpleName()),
                             template,
                             entityTitleAndDesc.getKey(),
                             entityTitleAndDesc.getValue(),
                             maybePkgName,
                             maybeParentType);
    }

    @Override
    public Class<? extends ISecurityToken> generateMainMenuItemToken(final MainMenuItemTokenSpec spec, final Optional<String> maybePkgName) {
        return generateToken(spec.itemType(),
                             spec.tokenSimpleName(),
                             MAIN_MENU_ITEM_ACCESS,
                             spec.itemTitle(),
                             spec.itemTitle(),
                             maybePkgName,
                             spec.maybeParentToken());
    }

    /// Generates a security token type.
    ///
    /// @param baseType  the type for which the token is generated; it provides the default package and the class loader
    /// @param titleParam  the parameter of [Template#forTitle()]
    /// @param descParam  the parameter of [Template#forDesc()]
    ///
    private static Class<? extends ISecurityToken> generateToken(
            final Class<?> baseType,
            final String tokenSimpleName,
            final Template template,
            final String titleParam,
            final String descParam,
            final Optional<String> maybePkgName,
            final Optional<Class<? extends ISecurityToken>> maybeParentType)
    {
        final var tokenFqn = Stream.of(maybePkgName.orElseGet(baseType::getPackageName), tokenSimpleName)
                .filter(not(String::isEmpty))
                .collect(Collectors.joining("."));

        final var tokenType = new ByteBuddy()
                .subclass(maybeParentType.orElse(ISecurityToken.class))
                .name(tokenFqn)
                .modifiers(Visibility.PUBLIC)
                .annotateType(AnnotationDescription.Builder.ofType(GeneratedFromTemplate.class).define("value", template).build())
                .defineField("TITLE", String.class, Visibility.PUBLIC, Ownership.STATIC, FieldManifestation.FINAL)
                    .value(format(template.forTitle(), titleParam))
                .defineField("DESC", String.class, Visibility.PUBLIC, Ownership.STATIC, FieldManifestation.FINAL)
                    .value(format(template.forDesc(), descParam))
                .make()
                .load(baseType.getClassLoader())
                .getLoaded();

        // Ensure that the generated type can be discovered by ClassesRetriever
        ClassesRetriever.registerClass(tokenType);

        return tokenType;
    }

}
