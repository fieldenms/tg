package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.DynamicEntityKey;
import ua.com.fielden.platform.entity.annotation.*;

/// An entity with a composite key, one member of which is invisible in entity centres only.
///
@KeyType(DynamicEntityKey.class)
@KeyTitle("Key")
public class EntityWithKeyMemberInvisibleInCentres extends AbstractEntity<DynamicEntityKey> {

    @IsProperty
    @MapTo
    @Title("Name")
    @CompositeKeyMember(1)
    private String name;

    @IsProperty
    @MapTo
    @Title("Code")
    @CompositeKeyMember(2)
    @Invisible(centreOnly = true)
    private String code;

    public String getName() {
        return name;
    }

    @Observable
    public EntityWithKeyMemberInvisibleInCentres setName(final String name) {
        this.name = name;
        return this;
    }

    public String getCode() {
        return code;
    }

    @Observable
    public EntityWithKeyMemberInvisibleInCentres setCode(final String code) {
        this.code = code;
        return this;
    }

}
