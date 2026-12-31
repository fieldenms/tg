package ua.com.fielden.platform.security.provider;

import com.google.common.collect.Iterables;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import ua.com.fielden.platform.audit.AuditUtils;
import ua.com.fielden.platform.audit.AuditingMode;
import ua.com.fielden.platform.audit.IAuditTypeFinder;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.Extends;
import ua.com.fielden.platform.reflection.ClassesRetriever;
import ua.com.fielden.platform.security.AuditModuleToken;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.exceptions.SecurityException;
import ua.com.fielden.platform.security.tokens.ISecurityTokenGenerator;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.tokens.Template;
import ua.com.fielden.platform.security.tokens.attachment.*;
import ua.com.fielden.platform.security.tokens.functional.PersistentEntityInfo_CanExecute_Token;
import ua.com.fielden.platform.security.tokens.open_simple_master.AttachmentMaster_CanOpen_Token;
import ua.com.fielden.platform.security.tokens.open_simple_master.DashboardRefreshFrequencyMaster_CanOpen_Token;
import ua.com.fielden.platform.security.tokens.open_simple_master.UserRoleMaster_CanOpen_Token;
import ua.com.fielden.platform.security.tokens.persistent.*;
import ua.com.fielden.platform.security.tokens.security_matrix.SecurityRoleAssociation_CanReadModel_Token;
import ua.com.fielden.platform.security.tokens.security_matrix.SecurityRoleAssociation_CanRead_Token;
import ua.com.fielden.platform.security.tokens.security_matrix.SecurityRoleAssociation_CanSave_Token;
import ua.com.fielden.platform.security.tokens.synthetic.DomainExplorer_CanReadModel_Token;
import ua.com.fielden.platform.security.tokens.synthetic.DomainExplorer_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.*;
import ua.com.fielden.platform.security.tokens.web_api.GraphiQL_CanExecute_Token;
import ua.com.fielden.platform.utils.CollectionUtil;
import ua.com.fielden.platform.utils.EntityUtils;
import ua.com.fielden.security.tokens.compound_master_menu.UserMaster_OpenMain_MenuItem_CanAccess_Token;
import ua.com.fielden.security.tokens.compound_master_menu.UserMaster_OpenUserAndRoleAssociation_MenuItem_CanAccess_Token;
import ua.com.fielden.security.tokens.open_compound_master.OpenUserMasterAction_CanOpen_Token;
import ua.com.fielden.security.tokens.open_simple_master.UserAndRoleAssociationMaster_CanOpen_Token;

import java.util.*;
import java.util.stream.Stream;

import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableCollection;
import static java.util.Collections.unmodifiableMap;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toCollection;
import static org.apache.commons.collections4.CollectionUtils.disjunction;
import static ua.com.fielden.platform.reflection.AnnotationReflector.requireAnnotation;

/// Tokens are accumulated from the following sources:
/// - The location of security tokens given by application properties `tokens.path` and `tokens.package` is scanned.
/// - Tokens for generated multi-inheritance types are dynamically generated.
/// - Tokens for synthetic audit-entity types are dynamically generated in package `${tokens.package}.audit`.
///   Also see [#tokensForAuditTypes].
/// - Tokens for the items of the main menu are dynamically generated in package `${tokens.package}.main_menu`.
///   They are added by [#registerMainMenuItemTokens], once the Web UI is configured.
///
/// **A fundamental assumption:** simple class names uniquely identify security tokens and entities.
///
@Singleton
public class SecurityTokenProvider implements ISecurityTokenProvider {

    public static final String
            ERR_UNREGISTERED_SECURITY_TOKENS = "There are %s unregistered tokens. They should be registered with [%s]. Unregistered tokens: [%s].",
            ERR_AMBIGUOUS_MAIN_MENU_ITEM_TOKEN = "Security token [%s] for main menu item [%s] cannot be generated: items are identified by types with the same simple name, [%s] and [%s].";

    static final String MAIN_MENU_TOKENS_PACKAGE = "main_menu";

    static final Set<Class<? extends ISecurityToken>> PLATFORM_TOKENS = Set.of(
            User_CanSave_Token.class,
            User_CanRead_Token.class,
            User_CanReadModel_Token.class,
            ReUser_CanRead_Token.class,
            ReUser_CanReadModel_Token.class,
            User_CanDelete_Token.class,
            OpenUserMasterAction_CanOpen_Token.class,
            UserMaster_OpenMain_MenuItem_CanAccess_Token.class,
            UserMaster_OpenUserAndRoleAssociation_MenuItem_CanAccess_Token.class,
            UserRole_CanSave_Token.class,
            UserRole_CanRead_Token.class,
            UserRole_CanReadModel_Token.class,
            UserRole_CanDelete_Token.class,
            UserRoleMaster_CanOpen_Token.class,
            UserAndRoleAssociation_CanRead_Token.class,
            UserAndRoleAssociation_CanReadModel_Token.class,
            UserAndRoleAssociation_CanSave_Token.class,
            UserAndRoleAssociationMaster_CanOpen_Token.class,
            SecurityRoleAssociation_CanRead_Token.class,
            SecurityRoleAssociation_CanSave_Token.class,
            SecurityRoleAssociation_CanReadModel_Token.class,
            Attachment_CanSave_Token.class,
            Attachment_CanRead_Token.class,
            Attachment_CanReadModel_Token.class,
            Attachment_CanDelete_Token.class,
            AttachmentMaster_CanOpen_Token.class,
            AttachmentDownload_CanExecute_Token.class,
            DashboardRefreshFrequencyUnit_CanRead_Token.class,
            DashboardRefreshFrequencyUnit_CanReadModel_Token.class,
            DashboardRefreshFrequency_CanSave_Token.class,
            DashboardRefreshFrequency_CanRead_Token.class,
            DashboardRefreshFrequency_CanReadModel_Token.class,
            DashboardRefreshFrequency_CanDelete_Token.class,
            DashboardRefreshFrequencyMaster_CanOpen_Token.class,
            DomainExplorer_CanRead_Token.class,
            DomainExplorer_CanReadModel_Token.class,
            KeyNumber_CanRead_Token.class,
            KeyNumber_CanReadModel_Token.class,
            GraphiQL_CanExecute_Token.class,
            UserDefinableHelp_CanSave_Token.class,
            PersistentEntityInfo_CanExecute_Token.class,
            AuditModuleToken.class);

    /// The tokens that this provider serves.
    /// Assigned in the constructor, then in [#init], and then by each [#registerMainMenuItemTokens], always as a new instance.
    /// Tokens can be registered while requests are served, and a single field lets each registration publish all of its tokens with one write.
    /// Each method that serves tokens reads this field once, so its answer comes from one registration, either the one before or the one after any that runs meanwhile.
    ///
    private volatile Tokens tokens;

    /// The tokens of a provider, by name, by simple name, and as a tree.
    /// None of them is modified after construction.
    /// The maps are wrapped rather than copied, as each caller passes maps that it has just built and does not modify afterwards.
    ///
    /// @param byName        token classes by their full names, used as a cache for obtaining a class by name
    /// @param bySimpleName  token classes by their simple names
    /// @param topLevelNodes the top-level token nodes, suitable for building of Security Matrix; `null` until [#init] builds them
    ///
    private record Tokens(
            Map<String, Class<? extends ISecurityToken>> byName,
            Map<String, Class<? extends ISecurityToken>> bySimpleName,
            SortedSet<SecurityTokenNode> topLevelNodes)
    {
        private Tokens {
            byName = unmodifiableMap(byName);
            bySimpleName = unmodifiableMap(bySimpleName);
        }
    }

    /// Assigned in [#init], and used to generate tokens for the items of the main menu.
    private ISecurityTokenGenerator generator;
    private String tokensPkgName;

    /// The "default" constructor that can be used by IoC.
    ///
    @Inject
    public SecurityTokenProvider(
            final @Named("tokens.path") String path,
            final @Named("tokens.package") String packageName
    ) {
        this(path, packageName, emptySet(), emptySet());
    }

    /// Creates security provider by automatically determining all security tokens available on the path within the specified package.
    /// May throw an exception as a result of failure to loaded token classes.
    ///
    /// @param path            a path to classes or a jar (requires jar file name too) where security tokens are located.
    /// @param packageName     a package name containing security tokens (sub-packages are traversed automatically).
    /// @param extraTokens     the additional tokens that belong neither to the standard platform ones not to the application specific ones, loaded dynamically "tokens.path".
    /// @param redundantTokens the tokens to be removed for consideration; in most cases this would only be relevant for some of the platform-level tokens that are not applicable for some applications.
    ///
    public SecurityTokenProvider(
            final String path,
            final String packageName,
            final Set<Class<? extends ISecurityToken>> extraTokens,
            final Set<Class<? extends ISecurityToken>> redundantTokens)
    {
        final Set<Class<? extends ISecurityToken>> allTokens = new HashSet<>(ClassesRetriever.getAllClassesInPackageDerivedFrom(path, packageName, ISecurityToken.class));
        allTokens.addAll(PLATFORM_TOKENS);
        allTokens.addAll(extraTokens);
        allTokens.removeAll(redundantTokens);
        final Map<String, Class<? extends ISecurityToken>> byName = new HashMap<>();
        final Map<String, Class<? extends ISecurityToken>> bySimpleName = new HashMap<>();
        allTokens.forEach(type -> { byName.put(type.getName(), type); bySimpleName.put(type.getSimpleName(), type); });
        if (byName.size() != bySimpleName.size()) {
            throw new SecurityException(ERR_DUPLICATE_SECURITY_TOKENS);
        }
        tokens = new Tokens(byName, bySimpleName, null);
    }

    /// Additional initialisation after the constructor.
    /// Called by the IoC framework.
    /// Synchronised as [#registerMainMenuItemTokens] is, so that registrations see the fields that it assigns.
    ///
    @Inject
    private synchronized void init(
            final AuditingMode auditingMode,
            final IAuditTypeFinder auditTypeFinder,
            final IApplicationDomainProvider appDomain,
            final ISecurityTokenGenerator generator,
            final @Named("tokens.package") String tokensPkgName)
    {
        this.generator = generator;
        this.tokensPkgName = tokensPkgName;

        final var byName = new HashMap<>(tokens.byName());
        final var bySimpleName = new HashMap<>(tokens.bySimpleName());

        registerTokensForMultiInheritanceEntities(appDomain, generator, tokensPkgName, byName, bySimpleName);

        if (auditingMode == AuditingMode.ENABLED) {
            registerAuditTokens(appDomain, auditTypeFinder, generator, tokensPkgName, byName, bySimpleName);
        }

        if (byName.size() != bySimpleName.size()) {
            throw new SecurityException(ERR_DUPLICATE_SECURITY_TOKENS);
        }

        tokens = new Tokens(byName, bySimpleName, buildTokenNodes(byName.values()));
    }

    private void registerTokensForMultiInheritanceEntities(
            final IApplicationDomainProvider appDomain,
            final ISecurityTokenGenerator generator,
            final String tokensPkgName,
            final Map<String, Class<? extends ISecurityToken>> byName,
            final Map<String, Class<? extends ISecurityToken>> bySimpleName)
    {
        appDomain.entityTypes()
                .stream()
                .filter(EntityUtils::isGeneratedMultiInheritanceEntityType)
                .flatMap(entityType -> tokensForMultiInheritanceEntity(entityType, generator, tokensPkgName))
                .forEach(tokenType -> {
                    byName.put(tokenType.getName(), tokenType);
                    bySimpleName.put(tokenType.getSimpleName(), tokenType);
                });
    }

    /// Provides tokens for a generated multi-inheritance entity type.
    /// This method generates [Template#READ] and [Template#READ_MODEL] tokens for each type.
    ///
    /// @param entityType     a generated multi-inheritance entity type
    /// @param generator      a token generator that should be used to generate tokens
    /// @param tokensPkgName  a destination package for tokens
    ///
    protected Stream<? extends Class<? extends ISecurityToken>> tokensForMultiInheritanceEntity(
            final Class<? extends AbstractEntity<?>> entityType,
            final ISecurityTokenGenerator generator,
            final String tokensPkgName)
    {
        final var specType = EntityUtils.specTypeFor(entityType);
        final var atExtends = requireAnnotation(specType, Extends.class);
        return Stream.of(Template.READ, Template.READ_MODEL)
                .map(templ -> generator.generateToken(entityType,
                                                      templ,
                                                      Optional.of(tokensPkgName),
                                                      Optional.of(atExtends.parentToken())));
    }

    private void registerAuditTokens(
            final IApplicationDomainProvider appDomain,
            final IAuditTypeFinder auditTypeFinder,
            final ISecurityTokenGenerator generator,
            final String tokensPkgName,
            final Map<String, Class<? extends ISecurityToken>> byName,
            final Map<String, Class<? extends ISecurityToken>> bySimpleName)
    {
        final var auditTokensPkgName = tokensPkgName + ".audit";

        appDomain.entityTypes().stream()
                .filter(AuditUtils::isAudited)
                .flatMap(ty -> tokensForAuditTypes(ty, auditTypeFinder, generator, auditTokensPkgName))
                .forEach(tok -> {
                    byName.put(tok.getName(), tok);
                    bySimpleName.put(tok.getSimpleName(), tok);
                });
    }

    /// Provides tokens for audit types corresponding to an audited type.
    /// This method generates [Template#READ] and [Template#READ_MODEL] tokens for each synthetic audit type.
    ///
    /// @param auditedType  the audited type whose audit types should be considered
    /// @param generator  token generator that should be used to generate audit tokens
    /// @param auditTokensPkgName  the destination package for audit tokens
    ///
    protected Stream<? extends Class<? extends ISecurityToken>> tokensForAuditTypes(
            final Class<? extends AbstractEntity<?>> auditedType,
            final IAuditTypeFinder auditTypeFinder,
            final ISecurityTokenGenerator generator,
            final String auditTokensPkgName)
    {
        final var navigator = auditTypeFinder.navigate(auditedType);
        return Stream.of(navigator.synAuditEntityType())
                .flatMap(auditType -> Stream.of(Template.READ, Template.READ_MODEL)
                        .map(templ -> generator.generateToken(auditType,
                                                              templ,
                                                              Optional.of(auditTokensPkgName),
                                                              Optional.of(AuditModuleToken.class))));
    }

    /// {@inheritDoc}
    ///
    /// Registrations are synchronised, so that each of them starts from the tokens of the previous one.
    ///
    @Override
    public synchronized void registerMainMenuItemTokens(final Collection<MainMenuItemTokenSpec> specs) {
        final var mainMenuTokensPkgName = tokensPkgName + "." + MAIN_MENU_TOKENS_PACKAGE;

        final Map<String, MainMenuItemTokenSpec> specsByTokenName = new LinkedHashMap<>();
        specs.forEach(spec -> {
            final var existingSpec = specsByTokenName.putIfAbsent(spec.tokenSimpleName(), spec);
            if (existingSpec != null && !existingSpec.itemType().equals(spec.itemType())) {
                throw new SecurityException(ERR_AMBIGUOUS_MAIN_MENU_ITEM_TOKEN.formatted(
                                            spec.tokenSimpleName(), spec.itemTitle(), existingSpec.itemType().getName(), spec.itemType().getName()));
            }
        });

        final var registered = tokens;
        final var byName = new HashMap<>(registered.byName());
        final var bySimpleName = new HashMap<>(registered.bySimpleName());
        specsByTokenName.forEach((tokenSimpleName, spec) -> {
            if (!registered.bySimpleName().containsKey(tokenSimpleName)) {
                final var token = generator.generateMainMenuItemToken(spec, Optional.of(mainMenuTokensPkgName));
                byName.put(token.getName(), token);
                bySimpleName.put(token.getSimpleName(), token);
            }
        });

        tokens = new Tokens(byName, bySimpleName, buildTokenNodes(byName.values()));
    }

    @Override
    public SortedSet<SecurityTokenNode> getTopLevelSecurityTokenNodes() {
        return Collections.unmodifiableSortedSet(tokens.topLevelNodes());
    }

    @Override
    public Collection<Class<? extends ISecurityToken>> allSecurityTokens() {
        return unmodifiableCollection(tokens.byName().values());
    }

    /// Returns a class representing a security token by its simple or full class name.
    ///
    /// @param tokenClassSimpleName a simple or a full class name for a security token.
    ///
    @SuppressWarnings("unchecked")
    @Override
    public <T extends ISecurityToken> Optional<Class<T>> getTokenByName(final String tokenClassSimpleName) {
        final var registered = tokens;
        final Class<T> classBySimpleName = (Class<T>) registered.bySimpleName().get(tokenClassSimpleName);
        return ofNullable(classBySimpleName != null ? classBySimpleName : (Class<T>) registered.byName().get(tokenClassSimpleName));
    }

    /// Transforms a set of security tokens into a hierarchy of [SecurityTokenNode] nodes.
    ///
    /// The result is a forest of trees (i.e. multiple trees), ordered according to the comparator, implemented by [SecurityTokenNode].
    /// Roots for each tree represent one of the top-level security tokens.
    ///
    /// `allTokens` must contain all tokens that are contained in the resulting forest of trees.
    /// For example, it is an error if `allTokens` contains a sub-token but does not contain its parent token.
    ///
    static SortedSet<SecurityTokenNode> buildTokenNodes(final Collection<Class<? extends ISecurityToken>> allTokens) {
        final Map<Class<? extends ISecurityToken>, SecurityTokenNode> tokenTypeToNode = new HashMap<>(Iterables.size(allTokens));
        allTokens.forEach(t -> buildTokenNodes_(t, tokenTypeToNode));

        if (tokenTypeToNode.size() != Iterables.size(allTokens)) {
            final var unregisteredTokens = disjunction(tokenTypeToNode.keySet(), allTokens);
            throw new SecurityException(ERR_UNREGISTERED_SECURITY_TOKENS.formatted(
                                        unregisteredTokens.size(),
                                        ISecurityTokenProvider.class.getSimpleName(),
                                        CollectionUtil.toString(unregisteredTokens, Class::getSimpleName, ", ")));
        }

        return tokenTypeToNode.values()
                .stream()
                .filter(node -> node.getSuperTokenNode() == null)
                .collect(toCollection(TreeSet::new));
    }

    /// Builds a token node for `tokenType`.
    /// Mutates `tokenTypeToNode` in the process.
    ///
    private static SecurityTokenNode buildTokenNodes_(
            final Class<? extends ISecurityToken> tokenType,
            final Map<Class<? extends ISecurityToken>, SecurityTokenNode> tokenTypeToNode)
    {
        final var existingTokenNode = tokenTypeToNode.get(tokenType);
        if (existingTokenNode != null) {
            return existingTokenNode;
        }
        else {
            final SecurityTokenNode tokenNode;
            final var superclass = tokenType.getSuperclass();
            // Sub-token
            if (ISecurityToken.class.isAssignableFrom(superclass)) {
                final var superTokenNode = buildTokenNodes_((Class) superclass, tokenTypeToNode);
                tokenNode = new SecurityTokenNode(tokenType, superTokenNode);
            }
            // Top-level token
            else {
                tokenNode = new SecurityTokenNode(tokenType, null);
            }
            tokenTypeToNode.put(tokenType, tokenNode);
            return tokenNode;
        }
    }

}
