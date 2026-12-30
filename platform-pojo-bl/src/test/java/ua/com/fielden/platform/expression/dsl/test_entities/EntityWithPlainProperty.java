package ua.com.fielden.platform.expression.dsl.test_entities;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;

/// A member of [UnionWithCommonProperties] with a common property that is plain, i.e., neither persistent nor calculated.
///
@KeyType(String.class)
@MapEntityTo
public class EntityWithPlainProperty extends AbstractEntity<String> {

    @IsProperty
    @MapTo
    private Integer persistentInBoth;

    @IsProperty
    private Integer persistentInOne;

    public Integer getPersistentInBoth() {
        return persistentInBoth;
    }

    @Observable
    public EntityWithPlainProperty setPersistentInBoth(final Integer persistentInBoth) {
        this.persistentInBoth = persistentInBoth;
        return this;
    }

    public Integer getPersistentInOne() {
        return persistentInOne;
    }

    @Observable
    public EntityWithPlainProperty setPersistentInOne(final Integer persistentInOne) {
        this.persistentInOne = persistentInOne;
        return this;
    }

}
