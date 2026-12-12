package ua.com.fielden.platform.security.session;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.DynamicEntityKey;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.security.user.User;

import java.util.Date;
import java.util.Optional;

/// Represents a user session.
/// It is used to persist and validate session authenticators.
/// It can also be used to analyse the current user sessions for expiry, last time of access, whether it was established from a trusted or untrusted device.
///
/// User session information is volatile.
/// It gets updated each time a new request comes in.
/// Session records may get removed completely.
///
@KeyType(DynamicEntityKey.class)
@CompanionObject(IUserSession.class)
@MapEntityTo
@DenyIntrospection
public class UserSession extends AbstractEntity<DynamicEntityKey> {

    public static final String
            USER = "user",
            SERIES_ID = "seriesId",
            EXPIRY_TIME = "expiryTime",
            TRUSTED = "trusted",
            LAST_ACCESS = "lastAccess",
            SID = "sid";

    @IsProperty
    @MapTo
    @Title(value = "User", desc = "User with whom the session is associated.")
    @CompositeKeyMember(1)
    @SkipEntityExistsValidation
    private User user;

    @IsProperty
    @MapTo
    @Title(value = "Series ID", desc = "Session series identifier, stored in a form of a hash code.")
    @CompositeKeyMember(2)
    private String seriesId;

    @IsProperty
    @MapTo
    @Title(value = "Expiry Time", desc = "Time when the session should expire.")
    private Date expiryTime;

    @IsProperty
    @MapTo
    @Title(value = "Trusted?", desc = "Indicates whether the session was initiated from a trusted device.")
    private boolean trusted;

    @IsProperty
    @MapTo
    @Title(value = "Last Access", desc = "The time when the session was last accessed.")
    private Date lastAccess;
    
    @IsProperty(length = 255)
    @MapTo
    @Title(value = "Session ID", desc = "A session ID, designed specifically to support SSO. This value should represent sid as provided during the establishment of an SSO session.")
    private String sid;

    private Optional<Authenticator> authenticator = Optional.empty();

    public UserSession setAuthenticator(final Authenticator authenticator) {
        this.authenticator = Optional.of(authenticator);
        return this;
    }

    public Optional<Authenticator> getAuthenticator() {
        return authenticator;
    }

    @Observable
    public UserSession setLastAccess(final Date lastAccess) {
        this.lastAccess = lastAccess;
        return this;
    }

    public Date getLastAccess() {
        return lastAccess;
    }

    @Observable
    public UserSession setTrusted(final boolean trusted) {
        this.trusted = trusted;
        return this;
    }

    public boolean isTrusted() {
        return trusted;
    }


    @Observable
    public UserSession setExpiryTime(final Date expiryTime) {
        this.expiryTime = expiryTime;
        return this;
    }

    public Date getExpiryTime() {
        return expiryTime;
    }

    @Observable
    public UserSession setSeriesId(final String seriesId) {
        this.seriesId = seriesId;
        return this;
    }

    public String getSeriesId() {
        return seriesId;
    }

    @Observable
    public UserSession setUser(final User user) {
        this.user = user;
        return this;
    }

    public User getUser() {
        return user;
    }

    @Observable
    public UserSession setSid(final String customData) {
        this.sid = customData;
        return this;
    }

    public String getSid() {
        return sid;
    }

}