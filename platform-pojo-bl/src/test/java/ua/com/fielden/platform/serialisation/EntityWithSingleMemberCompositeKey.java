package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.DynamicEntityKey;
import ua.com.fielden.platform.entity.annotation.*;

/// An entity with a composite key that has a single member.
///
@KeyType(DynamicEntityKey.class)
@KeyTitle("Key")
public class EntityWithSingleMemberCompositeKey extends AbstractEntity<DynamicEntityKey> {

    @IsProperty
    @MapTo
    @Title("Name")
    @CompositeKeyMember(1)
    private String name;

    public String getName() {
        return name;
    }

    @Observable
    public EntityWithSingleMemberCompositeKey setName(final String name) {
        this.name = name;
        return this;
    }

}
