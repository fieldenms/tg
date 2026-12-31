package ua.com.fielden.platform.security.user;

import com.google.inject.Inject;
import ua.com.fielden.platform.cypher.PasswordHasher;
import ua.com.fielden.platform.cypher.SessionIdentifierGenerator;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.QueryExecutionModel;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.types.either.Either;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;

/// DAO implementation of [UserSecretCo].
///
@EntityType(UserSecret.class)
public class UserSecretDao extends CommonEntityDao<UserSecret> implements UserSecretCo {

    private final SessionIdentifierGenerator crypto;
    private final PasswordHasher passwordHasher;

    @Inject
    protected UserSecretDao(final SessionIdentifierGenerator crypto, final PasswordHasher passwordHasher) {
        this.crypto = crypto;
        this.passwordHasher = passwordHasher;
    }

    @Override
    @SessionRequired
    public Either<Long, UserSecret> save(final UserSecret entity, final Optional<fetch<UserSecret>> maybeFetch) {
        return super.save(entity, maybeFetch);
    }

    @Override
    public final String hashPasswd(final String passwd, final String salt) {
        return passwordHasher.hash(passwd, salt);
    }

    @Override
    public final boolean verifyPasswd(final String passwd, final UserSecret secret) {
        return passwordHasher.verify(passwd, secret.getSalt(), secret.getPassword());
    }

    @Override
    protected IFetchProvider<UserSecret> createFetchProvider() {
        return super.createFetchProvider().with("key.email", "key.base", "salt", "password", "resetUuid");
    }

    @SessionRequired
    @Override
    public Optional<UserSecret> findByUsername(String username) {
        final EntityResultQueryModel<UserSecret> query = select(UserSecret.class).where().prop("key.key").eq().val(username).model();
        final QueryExecutionModel<UserSecret, EntityResultQueryModel<UserSecret>> qem = from(query).with(createFetchProvider().fetchModel()).model();
        return getEntityOptional(qem);
    }
    
    @Override
    @SessionRequired
    public int batchDelete(final Collection<Long> entitiesIds) {
        return defaultBatchDelete(entitiesIds);
    }

    @Override
    @SessionRequired
    public int batchDelete(EntityResultQueryModel<UserSecret> model) {
        return defaultBatchDelete(model);
    }

    @Override
    @SessionRequired
    public int batchDelete(final EntityResultQueryModel<UserSecret> model, final Map<String, Object> paramValues) {
        return defaultBatchDelete(model, paramValues);
    }
    
    @Override
    public String newSalt() {
        return crypto.genSalt();
    }

}
