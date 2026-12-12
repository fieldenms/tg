package ua.com.fielden.platform.security.user;

import com.google.common.net.UrlEscapers;
import com.google.inject.Inject;
import com.nulabinc.zxcvbn.Strength;
import com.nulabinc.zxcvbn.Zxcvbn;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.basic.config.IApplicationDomainProvider;
import ua.com.fielden.platform.basic.config.IApplicationSettings;
import ua.com.fielden.platform.basic.config.IApplicationSettings.AuthMode;
import ua.com.fielden.platform.cypher.SessionIdentifierGenerator;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.dao.exceptions.EntityCompanionException;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.exceptions.InvalidStateException;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.entity.query.model.OrderingModel;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.menu.UserFavouriteMenuItem;
import ua.com.fielden.platform.menu.UserMenuSection;
import ua.com.fielden.platform.menu.UserMenuSettings;
import ua.com.fielden.platform.mcp.McpAccessToken;
import ua.com.fielden.platform.mcp.McpAccessTokenCo;
import ua.com.fielden.platform.mcp.McpAuthorisationCode;
import ua.com.fielden.platform.mcp.McpAuthorisationCodeCo;
import ua.com.fielden.platform.pagination.IPage;
import ua.com.fielden.platform.processors.verify.annotation.SkipVerification;
import ua.com.fielden.platform.security.Authorise;
import ua.com.fielden.platform.security.exceptions.SecurityException;
import ua.com.fielden.platform.security.session.IUserSession;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.tokens.AlwaysAccessibleToken;
import ua.com.fielden.platform.security.tokens.user.User_CanDelete_Token;
import ua.com.fielden.platform.security.tokens.user.User_CanSave_Token;
import ua.com.fielden.platform.types.either.Either;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.ui.config.EntityLocatorConfig;
import ua.com.fielden.platform.ui.config.EntityMasterConfig;
import ua.com.fielden.platform.utils.EntityUtils;

import java.util.*;
import java.util.function.Function;

import static java.util.Optional.*;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.ActivatableAbstractEntity.ACTIVE;
import static ua.com.fielden.platform.entity.fetch.FetchModelReconstructor.reconstruct;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static ua.com.fielden.platform.security.user.User.*;
import static ua.com.fielden.platform.security.user.UserAndRoleAssociation.USER;
import static ua.com.fielden.platform.security.user.UserSecret.SECRET_RESET_UUID_SEPERATOR;
import static ua.com.fielden.platform.security.user.UserSecretCo.INITIAL_USER_UUID_EXPIRATION_IN_MINUTES;
import static ua.com.fielden.platform.security.user.UserSecretCo.resetUuidExpirationTime;
import static ua.com.fielden.platform.utils.CollectionUtil.listOf;

/// DAO implementation of [IUser].
///
@EntityType(User.class)
public class UserDao extends CommonEntityDao<User> implements IUser {

    private static final Logger LOGGER = getLogger();

    public static final String
            ERR_USER_ID_WAS_RETURNED_INSTEAD_OF_AN_INSTANCE = "Unexpected error: user ID [%s] was returned instead of an instance after saving user [%s].",
            ERR_INITIATING_PASSWORD_RESET = "Could not initiate password reset.",
            ERR_DELETING_USERS_WITH_ROLES = "Users assigned to roles can’t be deleted. Deactivate such users instead.",
            ERR_SELF_EDITING = "Users are not permitted to modify their own record.";

    private static final fetch<User> FETCH_USER_WITH_ROLES = fetch(User.class)
            .with(ACTIVE_ROLES, fetch(SynUserAndRoleAssociationActive.class))
            .with(INACTIVE_ROLES, fetch(SynUserAndRoleAssociationInactive.class));

    private static final String PARAM_USERNAME = "username";

    /// Queries for the active user identified by parameter [#PARAM_USERNAME] (case-insensitive) who can sign in with a password, in the RSO and SSO authentication modes.
    ///
    private static final EntityResultQueryModel<User>
            QUERY_PASSWORD_LOGIN_RSO = mkPasswordLoginQuery(false),
            QUERY_PASSWORD_LOGIN_SSO = mkPasswordLoginQuery(true);

    /// Queries for the secret of the user identified by parameter [#PARAM_USERNAME] (case-insensitive) who is inactive or can sign in with a password, in the RSO and SSO authentication modes.
    ///
    private static final EntityResultQueryModel<UserSecret>
            QUERY_LOCKOUT_USER_SECRET_RSO = mkLockoutUserSecretQuery(false),
            QUERY_LOCKOUT_USER_SECRET_SSO = mkLockoutUserSecretQuery(true);

    private final INewUserNotifier newUserNotifier;
    private final SessionIdentifierGenerator crypto;
    private final IApplicationSettings appSettings;
    private final IApplicationDomainProvider appDomain;

    @Inject
    public UserDao(
            final INewUserNotifier newUserNotifier,
            final SessionIdentifierGenerator crypto,
            final IApplicationSettings appSettings,
            final IApplicationDomainProvider appDomain)
    {
        this.newUserNotifier = newUserNotifier;
        this.crypto = crypto;
        this.appSettings = appSettings;
        this.appDomain = appDomain;
    }

    private boolean ssoMode() {
        return appSettings.authMode() == AuthMode.SSO;
    }

    @Override
    public User new_() {
        final User newUser = super.new_();
        newUser.getProperty(User.SSO_ONLY).setValue(ssoMode(), /* enforce */ true); // set ssoOnly to reflect the current authentication mode; set forcibly to ensure execution of UserSsoOnlyDefiner, which processes the meta-property
        newUser.getProperty(User.BASED_ON_USER).setRequired(true);
        return newUser;
    }

    @Override
    @SessionRequired
    @SkipVerification
    public User save(final User user) {
        // Use a fetch model that includes calculated properties, which would not get included in a reconstructed fetch model.
        return save(user, of(FETCH_PROVIDER.fetchModel())).orElseThrow(id -> new EntityCompanionException(ERR_USER_ID_WAS_RETURNED_INSTEAD_OF_AN_INSTANCE.formatted(id, user)));
    }

    @Override
    @Authorise(User_CanSave_Token.class)
    @SessionRequired
    public Either<Long, User> save(final User user, final Optional<fetch<User>> maybeFetch) {
        if (User.system_users.VIRTUAL_USER.matches(user)) {
            throw new SecurityException("VIRTUAL_USER cannot be persisted.");
        }

        final var currUser = getUser();
        if (currUser == null) {
            throw new SecurityException("Current user is required to save changes.");
        }
        if (!appSettings.usersSelfEdit() && EntityUtils.equalsEx(user.getId(), currUser.getId()) && user.isDirty()) {
            throw new SecurityException(ERR_SELF_EDITING);
        }

        user.isValid().ifFailure(Result::throwRuntime);
        if (user.isPersisted() && !user.isActive() && user.getProperty(ACTIVE).isDirty()) {
            // Remove all authenticated sessions if the user is being deactivated.
            final IUserSession coUserSession = co(UserSession.class);
            coUserSession.clearAll(user);
            final UserSecretCo coUserSecrete = co(UserSecret.class);
            coUserSecrete.batchDelete(listOf(user.getId()));

            if (appDomain.contains(McpAccessToken.class)) {
                final McpAccessTokenCo coMcpAccessToken = co(McpAccessToken.class);
                coMcpAccessToken.revokeAllForUser(user);
                final McpAuthorisationCodeCo coMcpAuthorisationCode = co(McpAuthorisationCode.class);
                coMcpAuthorisationCode.revokeAllForUser(user);
            }
        }

        // If a new active user is being created then need to send an activation email, but only if the user is not restricted to SSO only for an application in the SSO mode.
        // This is possible only if an email address is associated with the user, which is required for active users.
        // There could also be a situation where an inactive existing user, who did not have their password set in the first place, is being activated... this also warrants an activation email.
        final Either<Long, User> savedUser;
        if ((!user.isPersisted() && user.isActive() && notRestrictedToSsoOnly(user)) ||
            ( user.isPersisted() && user.isActive() && notRestrictedToSsoOnly(user) && user.getProperty(ACTIVE).isDirty() && passwordNotAssigned(user))) {
            savedUser = super.save(user, Optional.of(reconstruct(user).unionWith(maybeFetch)));
            final Function<Long, EntityCompanionException> error = (Long id) -> new EntityCompanionException(ERR_USER_ID_WAS_RETURNED_INSTEAD_OF_AN_INSTANCE.formatted(id, user));
            // The activation link expires by the server clock, against which reset links are validated.
            final Date expirationTime = serverNow().plusMinutes(INITIAL_USER_UUID_EXPIRATION_IN_MINUTES).toDate();
            newUserNotifier.notify(assignPasswordResetUuid(savedUser.orElseThrow(error).getKey(), expirationTime).orElseThrow(() -> new SecurityException(ERR_INITIATING_PASSWORD_RESET)));
        } else {
            savedUser = super.save(user, maybeFetch);
        }

        return savedUser;
    }

    /// A helper predicate, which returns `true` for users who are not restricted to SSO only in the SSO authentication mode.
    ///
    private boolean notRestrictedToSsoOnly(final User user) {
        return !ssoMode() || !user.isSsoOnly();
    }

    private Boolean passwordNotAssigned(final User user) {
        return co(UserSecret.class).findByIdOptional(user.getId()).map(us -> isEmpty(us.getPassword())).orElse(true);
    }

    @Override
    public List<? extends UserRole> findAllUserRoles() {
        return this.<UserRoleCo, UserRole>co$(UserRole.class).findAll();
    }

    @Override
    public List<User> findAllUsers() {
        return findAllUsersWithRoles();
    }

    @Override
    public IPage<? extends User> firstPageOfUsersWithRoles(final int capacity) {
        final EntityResultQueryModel<User> model = select(User.class).where().prop(AbstractEntity.KEY).isNotNull().model();
        final OrderingModel orderBy = orderBy().prop(AbstractEntity.KEY).asc().model();
        return firstPage(from(model).with(FETCH_USER_WITH_ROLES).with(orderBy).model(), capacity);
    }

    private void saveAssociation(final Set<UserAndRoleAssociation> associations) {
        for (final UserAndRoleAssociation association : associations) {
            co$(UserAndRoleAssociation.class).save(association);
        }
    }

    @Override
    public User findUserByIdWithRoles(final Long id) {
        return findById(id, FETCH_USER_WITH_ROLES);
    }

    @Override
    public User findUserByKeyWithRoles(final String key) {
        final EntityResultQueryModel<User> query = select(User.class).where().prop(AbstractEntity.KEY).eq().val(key).model();
        return getEntity(from(query).with(FETCH_USER_WITH_ROLES).model());
    }

    @Override
    public List<User> findAllUsersWithRoles() {
        final EntityResultQueryModel<User> model = select(User.class).where().prop(AbstractEntity.KEY).isNotNull().model();
        final OrderingModel orderBy = orderBy().prop(AbstractEntity.KEY).asc().model();
        return getAllEntities(from(model).with(FETCH_USER_WITH_ROLES).with(orderBy).model());
    }

    @Override
    public User findUser(final String username) {
        // it is critical that the fetch is as tight here as possible in order not to leak any sensitive info to the client
        final fetch<User> fetch = fetchOnly(User.class).with(KEY).with(ACTIVE).with("base").with("basedOnUser", fetchIdOnly(User.class));
        return findByKeyAndFetch(fetch, username);
    }

    @Override
    public IFetchProvider<User> createFetchProvider() {
        return IUser.FETCH_PROVIDER;
    }

    /// A convenient method that either returns an instance of [UserSecret] that is already associated with `user`,
    /// or a new instance of [UserSecret].
    ///
    private UserSecret findOrCreateNewSecret(final User user, final UserSecretCo coUserSecret) {
        if (!user.isPersisted()) {
            throw new SecurityException("User must be persisted.");
        }
        return coUserSecret.findByIdOptional(user.getId(), coUserSecret.getFetchProvider().fetchModel()).orElseGet(() -> coUserSecret.new_().setKey(user));
    }

    @Override
    // @SessionRequired(allowNestedScope = false) -- not here to keep user deactivation and deletion of user secrets in separate transactions.
    @Authorise(AlwaysAccessibleToken.class)
    public void lockoutUser(final String username) {
        // Each step runs in its own transaction, which is rolled back if the step fails, so that the other step is still performed.
        // Deletion of the secret makes the lockout effective even if deactivation fails, as the user can no longer sign in with a password.
        try {
            deactivateLockoutUser(username);
        } catch (final Exception ex) {
            LOGGER.error(() -> "Could not deactivate user [%s].".formatted(username), ex);
        }
        try {
            deleteLockoutUserSecrets(username);
        } catch (final Exception ex) {
            LOGGER.error(() -> "Could not delete the secrets of user [%s].".formatted(username), ex);
        }
    }

    @SessionRequired(allowNestedScope = false)
    protected void deactivateLockoutUser(final String username) {
        // Deactivate the user if they can sign in with a password; deactivation also removes their secret.
        final IUser co$User = co$(User.class);
        co$User.getEntityOptional(from(passwordLoginQuery()).with(getFetchProvider().fetchModel()).with(PARAM_USERNAME, username).model())
                .ifPresent(user -> save(user.setActive(false), empty()));
    }

    @SessionRequired(allowNestedScope = false)
    protected void deleteLockoutUserSecrets(final String username) {
        // Delete the secret of the user who can sign in with a password, in case their deactivation failed, or who is inactive.
        final UserSecretCo coUserSecret = co(UserSecret.class);
        coUserSecret.batchDelete(ssoMode() ? QUERY_LOCKOUT_USER_SECRET_SSO : QUERY_LOCKOUT_USER_SECRET_RSO, Map.of(PARAM_USERNAME, username));
    }

    @Override
    public boolean canSignInWithPassword(final String username) {
        return exists(passwordLoginQuery(), Map.of(PARAM_USERNAME, username));
    }

    /// The query for the user who can sign in with a password in the current authentication mode.
    ///
    private EntityResultQueryModel<User> passwordLoginQuery() {
        return ssoMode() ? QUERY_PASSWORD_LOGIN_SSO : QUERY_PASSWORD_LOGIN_RSO;
    }

    /// Creates a query for the active user identified by parameter [#PARAM_USERNAME] (case-insensitive) who, in the SSO authentication mode, is not restricted to SSO only.
    ///
    private static EntityResultQueryModel<User> mkPasswordLoginQuery(final boolean ssoMode) {
        return select(User.class).where()
                .prop(ACTIVE).eq().val(true)
                .and().lowerCase().prop(KEY).eq().lowerCase().param(PARAM_USERNAME)
                .and().condition(ssoMode ? cond().prop(User.SSO_ONLY).eq().val(false).model() : emptyCondition())
                .model();
    }

    /// Creates a query for the secret of the user identified by parameter [#PARAM_USERNAME] (case-insensitive) who is inactive or, as determined by [#mkPasswordLoginQuery(boolean)], can sign in with a password.
    ///
    private static EntityResultQueryModel<UserSecret> mkLockoutUserSecretQuery(final boolean ssoMode) {
        return select(UserSecret.class).where()
                .lowerCase().prop("key.key").eq().lowerCase().param(PARAM_USERNAME)
                .and().begin()
                    .prop("key.active").eq().val(false)
                    .or().prop(KEY).in().model(mkPasswordLoginQuery(ssoMode))
                .end()
                .model();
    }

    @Override
    @SessionRequired
    @Authorise(AlwaysAccessibleToken.class)
    public UserSecret resetPasswd(final User forUser, final String passwd) {
        try {
            final User user = forUser.isInstrumented() && forUser.isDirty() ? save(forUser) : forUser;

            final UserSecretCo co$UserSecret = co$(UserSecret.class);
            final UserSecret secret = findOrCreateNewSecret(user, co$UserSecret);
            // salt needs to be unique... at least amongst the users
            // it should be unique algorithmically, but let's be defensive and regenerate the salt if it conflicts with existing values
            secret.setSalt(crypto.genSalt());
            final MetaProperty<String> saltProp = secret.getProperty("salt");
            final int maxTries = 1000;
            int tries = 1;
            while (!saltProp.isValid() && tries < maxTries) {
                secret.setSalt(crypto.genSalt());
                tries++;
            }
            // we've tried hard, so if the salt is still not unique than bad luck...
            if (!saltProp.isValid()) {
                throw saltProp.getFirstFailure();
            }
            secret.setPassword(co$UserSecret.hashPasswd(passwd, secret.getSalt()));
            secret.setResetUuid(null);
            final UserSecret savedSecret = co$UserSecret.save(secret);

            // clear all the current user sessions
            this.<IUserSession, UserSession>co$(UserSession.class).clearAll(savedSecret.getKey());
            return savedSecret;
        } catch (final Exception ex) {
            LOGGER.warn("Could not reset password for user [%s].", ex);
            throw new SecurityException("Could not reset user password.", ex);
        }
    }

    @Override
    public boolean isPasswordStrong(final String passwd) {
        final Zxcvbn zxcvbn = new Zxcvbn();
        final Strength strength = zxcvbn.measure(passwd);
        final double strengthTarget = (1 * 365 /* years */ + 90 /* days */ ) * 24 /* hours*/ * 60 /* minutes */ * 60 /* seconds */;
        final double secondsToCrack = strength.getCrackTimeSeconds().getOnlineNoThrottling10perSecond();
        return strengthTarget <= secondsToCrack;
    }

    @Override
    public Optional<User> findUserByResetUuid(final String uuid) {
        if (isEmpty(uuid)) {
            throw new SecurityException("User password resetting UUID cannot be empty.");
        }

        final String[] uuidParts = uuid.split(SECRET_RESET_UUID_SEPERATOR);
        if (uuidParts.length != 3) {
            return empty();
        }

        final EntityResultQueryModel<User> query = select(UserSecret.class)
                .where().prop("resetUuid").eq().val(uuid)
                .yield().prop("key").modelAsEntity(User.class);

        final User user = getEntity(from(query).with(fetchAll(User.class)).model());
        return ofNullable(user);
    }

    @Override
    public Optional<UserSecret> assignPasswordResetUuid(final String usernameOrEmail, final Date expirationTime) {
        return findUserForPasswordReset(usernameOrEmail).map(user -> assignPasswordResetUuid(user, expirationTime));
    }

    @Override
    public Optional<User> findUserForPasswordReset(final String usernameOrEmail) {
        final var query = select(User.class)
                .where()
                .prop(ACTIVE).eq().val(true)
                .and()
                .begin()
                    .lowerCase().prop(KEY).eq().lowerCase().val(usernameOrEmail).or()
                    .lowerCase().prop(EMAIL).eq().lowerCase().val(usernameOrEmail)
                .end()
                // In SSO mode exclude users restricted to SSO only.
                .and().condition(ssoMode() ? cond().prop(User.SSO_ONLY).eq().val(false).model() : emptyCondition())
                .model();
        return ofNullable(getEntity(from(query).with(fetchAll(User.class)).model()));
    }

    @Override
    public UserSecret assignPasswordResetUuid(final User user, final Date expirationTime) {
        final UserSecretCo co$UserSecret = co$(UserSecret.class);
        return assignPasswordResetUuid(user, findOrCreateNewSecret(user, co$UserSecret), expirationTime, co$UserSecret);
    }

    @Override
    public UserSecret findOrAssignPasswordResetUuid(final User user, final Date validUntil, final Date expirationTime) {
        final UserSecretCo co$UserSecret = co$(UserSecret.class);
        final UserSecret secret = findOrCreateNewSecret(user, co$UserSecret);
        final boolean keepAssigned = resetUuidExpirationTime(secret.getResetUuid())
                .filter(assignedExpirationTime -> validUntil.before(assignedExpirationTime) && !assignedExpirationTime.after(expirationTime))
                .isPresent();
        return keepAssigned ? secret : assignPasswordResetUuid(user, secret, expirationTime, co$UserSecret);
    }

    private UserSecret assignPasswordResetUuid(final User user, final UserSecret secret, final Date expirationTime, final UserSecretCo co$UserSecret) {
        final long expirationTimeMillis = expirationTime.getTime();
        final String uuid = "%s%s%s%s%s".formatted(user.getKey(), SECRET_RESET_UUID_SEPERATOR, crypto.nextSessionId(), SECRET_RESET_UUID_SEPERATOR, expirationTimeMillis);
        final var encodedUuid = UrlEscapers.urlFragmentEscaper().escape(uuid);
        return co$UserSecret.save(secret.setResetUuid(encodedUuid));
    }

    @Override
    @SessionRequired
    public boolean isPasswordResetUuidValid(final String uuid, final Date now) {
        final Optional<User> user = findUserByResetUuid(uuid);
        // If there is no user associated with UUID then it cannot be valid.
        if (user.isEmpty()) {
            return false;
        } else {
            // If a corresponding user was found, then UUID needs to be checked for expiration.
            final boolean expired = resetUuidExpirationTime(uuid).map(expirationTime -> !now.before(expirationTime)).orElse(true);
            if (expired) {
                // Remove expired UUID.
                final UserSecretCo co$UserSecret = co$(UserSecret.class);
                final UserSecret secret = findOrCreateNewSecret(user.get(), co$UserSecret);
                co$UserSecret.save(secret.setResetUuid(null));
            }

            return !expired;
        }
    }

    @Override
    @SessionRequired
    @Authorise(User_CanDelete_Token.class)
    public int batchDelete(final Collection<Long> userIds) {
        // first clear and remove all user sessions
        for (final Long userId: userIds) {
            final User user = findById(userId, fetchAll(User.class));
            this.<IUserSession, UserSession>co$(UserSession.class).clearAll(user);
        }

        final var qUserRoleAssociations = select(UserAndRoleAssociation.class).where().prop(USER + "." + ID).in().values(userIds).model();
        if (co$(UserAndRoleAssociation.class).exists(qUserRoleAssociations)) {
            throw new InvalidStateException(ERR_DELETING_USERS_WITH_ROLES);
        }

        final EntityResultQueryModel<EntityLocatorConfig> qEntityLocatorConfig = select(EntityLocatorConfig.class).where().prop("owner.id").in().values(userIds).model();
        this.co$(EntityLocatorConfig.class).batchDelete(qEntityLocatorConfig);

        final EntityResultQueryModel<EntityMasterConfig> qEntityMasterConfig = select(EntityMasterConfig.class).where().prop("owner.id").in().values(userIds).model();
        this.co$(EntityMasterConfig.class).batchDelete(qEntityMasterConfig);

        final EntityResultQueryModel<EntityCentreConfig> qEntityCentreConfig = select(EntityCentreConfig.class).where().prop("owner.id").in().values(userIds).model();
        this.co$(EntityCentreConfig.class).batchDelete(qEntityCentreConfig);

        // The menu settings of users.
        co$(UserMenuSettings.class).batchDelete(select(UserMenuSettings.class).where().prop(USER + "." + ID).in().values(userIds).model());
        co$(UserMenuSection.class).batchDelete(select(UserMenuSection.class).where().prop(USER + "." + ID).in().values(userIds).model());
        co$(UserFavouriteMenuItem.class).batchDelete(select(UserFavouriteMenuItem.class).where().prop(USER + "." + ID).in().values(userIds).model());

        // let's remove secrets for all users
        co$(UserSecret.class).batchDelete(userIds);

        // and only now can we delete users
        return defaultBatchDelete(userIds);
    }
}
