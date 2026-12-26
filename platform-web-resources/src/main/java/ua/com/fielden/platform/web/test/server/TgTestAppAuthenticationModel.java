package ua.com.fielden.platform.web.test.server;

import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.error.Result.failure;
import static ua.com.fielden.platform.error.Result.successful;

import com.google.inject.Inject;

import ua.com.fielden.platform.dao.QueryExecutionModel;
import ua.com.fielden.platform.entity.query.fluent.fetch;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;
import ua.com.fielden.platform.security.user.IAuthenticationModel;
import ua.com.fielden.platform.security.user.UserSecretCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserSecret;

/**
 * This is an authentication model for the TG test application.
 * It it extremely simplistic, just makes sure that there is a user with the specified <code>username</code>.
 *
 * @author TG Team
 *
 */
public class TgTestAppAuthenticationModel implements IAuthenticationModel {

    private final UserSecretCo coUserSecret;

    @Inject
    public TgTestAppAuthenticationModel(final UserSecretCo coUserSecret) {
        this.coUserSecret = coUserSecret;
    }

    @Override
    public Result authenticate(final String username, final String password) {
        try {
            final Result result = failure("The presented login credentials are not recognized.");
            // check attempts to login in with UNIT_TEST_USER and fail those
            if (User.system_users.UNIT_TEST_USER.matches(username)) {
                return result;
            }

            final EntityResultQueryModel<UserSecret> query = select(UserSecret.class).where().lowerCase().prop("key.key").eq().lowerCase().val(username).and().prop("key.active").eq().val(true).model();
            final fetch<UserSecret> fetch = coUserSecret.getFetchProvider().fetchModel();
            final QueryExecutionModel<UserSecret, EntityResultQueryModel<UserSecret>> qem = from(query).with(fetch).model();
            
            return coUserSecret.getEntityOptional(qem)
                    .map(secret -> coUserSecret.verifyPasswd(password, secret) ? successful(secret.getKey()) : result)
                    .orElse(result);

        } catch (final PasswordHasherBusyException ex) {
            throw ex;
        } catch (final Exception ex) {
            return failure(ex);
        }
    }

}
