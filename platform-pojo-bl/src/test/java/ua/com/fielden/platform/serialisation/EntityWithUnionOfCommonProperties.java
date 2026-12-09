package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;

/// An entity with a property of union type [UnionEntityWithCommonProperties].
///
@KeyType(String.class)
@KeyTitle("Key")
public class EntityWithUnionOfCommonProperties extends AbstractEntity<String> {

    @IsProperty
    @MapTo
    @Title("Union")
    private UnionEntityWithCommonProperties union;

    public UnionEntityWithCommonProperties getUnion() {
        return union;
    }

    @Observable
    public EntityWithUnionOfCommonProperties setUnion(final UnionEntityWithCommonProperties union) {
        this.union = union;
        return this;
    }

}
