package ua.com.fielden.platform.security.user;

import com.google.common.collect.Streams;
import com.google.inject.Inject;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.IEntityAggregatesOperations;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.security.Authorise;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.security_matrix.SecurityRoleAssociation_CanSave_Token;
import ua.com.fielden.platform.types.either.Either;
import ua.com.fielden.platform.utils.StreamUtils;

import java.util.*;

import static java.util.Optional.empty;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.partitioningBy;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.companion.helper.KeyConditionBuilder.createQueryByKeyFor;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.ActivatableAbstractEntity.ACTIVE;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static ua.com.fielden.platform.security.provider.ISecurityTokenProvider.MissingSecurityTokenPlaceholder;
import static ua.com.fielden.platform.security.user.SecurityRoleAssociation.ROLE;
import static ua.com.fielden.platform.security.user.SecurityRoleAssociation.SECURITY_TOKEN;

/// DAO implementation of [SecurityRoleAssociationCo].
///
@EntityType(SecurityRoleAssociation.class)
public class SecurityRoleAssociationDao extends CommonEntityDao<SecurityRoleAssociation> implements SecurityRoleAssociationCo {

    private static final Logger LOGGER = getLogger();
    private static final int MAX_NUMBER_OF_PARAMS = 500;

    public static final String MSG_DELETED_SECURITY_ROLE_ASSOCIATIONS_WITH_NON_EXISTING_TOKENS = "Deleted [%s] security role associations with non-existing tokens, which are followed by their roles: %s.";

    /// The aliases of the yields that describe associations, see [#describeAssociations(List)].
    private static final String TOKEN_NAME = "tokenName", ROLE_KEY = "roleKey";

    private final IEntityAggregatesOperations coAggregates;

    @Inject
    protected SecurityRoleAssociationDao(final IEntityAggregatesOperations coAggregates) {
        this.coAggregates = coAggregates;
    }

    @Override
    public SecurityRoleAssociation new_() {
        return super.new_().setActive(true);
    }

    @Override
    protected IFetchProvider<SecurityRoleAssociation> createFetchProvider() {
        return FETCH_PROVIDER;
    }

    @Override
    @SessionRequired
    @Authorise(SecurityRoleAssociation_CanSave_Token.class)
    public Either<Long, SecurityRoleAssociation> save(final SecurityRoleAssociation entity, final Optional<fetch<SecurityRoleAssociation>> maybeFetch) {
        return super.save(entity, maybeFetch);
    }

    @Override
    @SessionRequired
    public List<SecurityRoleAssociation> findAssociationsFor(final Class<? extends ISecurityToken> securityToken) {
        final var model = select(SecurityRoleAssociation.class).where()
                .prop(SECURITY_TOKEN).eq().val(securityToken.getName()).and()
                .prop(ACTIVE).eq().val(true).model();
        final var orderBy = orderBy().prop(ROLE).asc().model();
        return getAllEntities(from(model).with(fetchAll(SecurityRoleAssociation.class)).with(orderBy).model());
    }

    @Override
    @SessionRequired
    public Map<Class<? extends ISecurityToken>, Set<UserRole>> findAllAssociations() {

        final var model = select(SecurityRoleAssociation.class).where().prop(ACTIVE).eq().val(true).model();

        final Map<Boolean, List<SecurityRoleAssociation>> partitionedAssociations = getAllEntities(from(model).with(fetchAll(SecurityRoleAssociation.class)).model()).stream()
                .collect(partitioningBy(association -> !association.getSecurityToken().equals(MissingSecurityTokenPlaceholder.class)));

        // Delete [SecurityRoleAssociation] records that reference non-existing security tokens.
        // This is more of an opportunistic data cleanup.
        // The names of the tokens and the keys of the roles are logged, so that the associations can be restored, e.g., if they were deleted by mistake.
        // The `defaultBatchDelete` is used to delete records by their IDs.
        final var toDelete = partitionedAssociations.get(false).stream().map(SecurityRoleAssociation::getId).toList();
        if (!toDelete.isEmpty()) {
            final var deletedAssociations = describeAssociations(toDelete);
            final var deletedCount = defaultBatchDelete(toDelete);
            LOGGER.info(() -> MSG_DELETED_SECURITY_ROLE_ASSOCIATIONS_WITH_NON_EXISTING_TOKENS.formatted(deletedCount, deletedAssociations));
        }

        // Transform [SecurityRoleAssociation] to a map between security tokens and [UserRole] records with access to those tokens.
        final Map<Class<? extends ISecurityToken>, Set<UserRole>> associationMap = new HashMap<>();
        partitionedAssociations.get(true).forEach(association -> {
            final var roles = associationMap.computeIfAbsent(association.getSecurityToken(), k -> new HashSet<>());
            roles.add(association.getRole());
        });
        return associationMap;
    }

    /// Describes the associations with `ids` by the names of their tokens, each followed by the keys of its roles, e.g., `a.b.Some_CanRead_Token [ROLE_A, ROLE_B]`.
    ///
    /// The names are yielded as strings, as stored, since a token that does not exist is read as [MissingSecurityTokenPlaceholder].
    ///
    private String describeAssociations(final List<Long> ids) {
        final Map<String, SortedSet<String>> rolesByToken = new TreeMap<>();
        StreamUtils.windowed(ids.stream(), MAX_NUMBER_OF_PARAMS).forEach(window -> {
            final var query = select(SecurityRoleAssociation.class).where().prop(ID).in().values(window.toArray())
                    .yield().concat().prop(SECURITY_TOKEN).with().val("").end().as(TOKEN_NAME)
                    .yield().prop(ROLE + "." + KEY).as(ROLE_KEY)
                    .modelAsAggregate();
            coAggregates.getAllEntities(from(query).model())
                    .forEach(association -> rolesByToken.computeIfAbsent(association.get(TOKEN_NAME), _ -> new TreeSet<>()).add(association.get(ROLE_KEY)));
        });
        return rolesByToken.entrySet().stream().map(entry -> entry.getKey() + " " + entry.getValue()).collect(joining(", "));
    }

    @Override
    @SessionRequired
    public int countActiveAssociations(final User user, final Class<? extends ISecurityToken> token) {
        return count(selectActiveAssociations(user, token));
    }

    @Override
    public EntityResultQueryModel<SecurityRoleAssociation> selectActiveAssociations(final User user, final Class<? extends ISecurityToken>... tokens) {
        return selectActiveAssociations(user, Arrays.asList(tokens));
    }

    @Override
    public EntityResultQueryModel<SecurityRoleAssociation> selectActiveAssociations(
            final User user,
            final Iterable<? extends Class<? extends ISecurityToken>> tokens)
    {
        final var subModel = select(UserAndRoleAssociation.class)
                .where()
                .prop(ACTIVE).eq().val(true).and()
                .prop("user").eq().val(user)
                .and().prop("userRole.active").eq().val(true) // filter out association with inactive roles
                .and().prop("userRole.id").eq().prop("sra.role.id").model();
        return select(SecurityRoleAssociation.class).as("sra")
                .where()
                .prop("sra.securityToken").in().values(Streams.stream(tokens).map(Class::getName).toList())
                .and().prop("sra.active").eq().val(true)
                .and().exists(subModel).model();
    }

    @Override
    @SessionRequired
    public void removeAssociations(final Collection<SecurityRoleAssociation> associations) {
        // Update all existing associations.
        StreamUtils.windowed(associations.stream(), MAX_NUMBER_OF_PARAMS)
                .forEach(window -> {
                    createQueryByKeyFor(getDbVersion(), getEntityType(), getKeyType(), window)
                            .ifPresent(query -> {
                                getAllEntities(from(query).with(FETCH_MODEL).model())
                                        .forEach(assoc -> save(assoc.setActive(false), empty()));
                            });
                });
    }

    @Override
    @SessionRequired
    public void addAssociations(final Collection<SecurityRoleAssociation> associations) {
        final Set<SecurityRoleAssociation> notFoundAssociations = new HashSet<>(associations);

        // Update all existing associations.
        StreamUtils.windowed(associations.stream(), MAX_NUMBER_OF_PARAMS)
            .forEach(window -> {
                createQueryByKeyFor(getDbVersion(), getEntityType(), getKeyType(), window)
                        .ifPresent(query -> {
                            final var foundAssociations = getAllEntities(from(query).with(FETCH_MODEL).model());
                            foundAssociations.forEach(assoc -> {
                                save(assoc.setActive(true), empty());
                                notFoundAssociations.remove(assoc);
                            });
                        });
            });

        // Create all non-existing associations.
        for (final var association : notFoundAssociations) {
            association.setActive(true);
            this.save(association, empty());
        }
    }

}
