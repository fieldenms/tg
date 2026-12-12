package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;

/// An entity that redeclares property `key` as invisible, which is an incorrect definition.
///
@KeyType(String.class)
@KeyTitle("Key")
public class EntityWithInvisibleKey extends AbstractEntity<String> {

    @IsProperty
    @MapTo
    @Invisible
    private String key;

    @Override
    public String getKey() {
        return key;
    }

    @Override
    @Observable
    public EntityWithInvisibleKey setKey(final String key) {
        this.key = key;
        return this;
    }

}
