package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.entity.annotation.Title;
import ua.com.fielden.platform.serialisation.jackson.entities.EmptyEntity;
import ua.com.fielden.platform.serialisation.jackson.entities.OtherEntity;

/// A union entity, one union property of which is invisible, which is an incorrect definition.
///
public class UnionEntityWithInvisibleProperty extends AbstractUnionEntity {

    @IsProperty
    @Title("Empty")
    private EmptyEntity empty;

    @IsProperty
    @Title("Other")
    @Invisible
    private OtherEntity other;

    public EmptyEntity getEmpty() {
        return empty;
    }

    @Observable
    public UnionEntityWithInvisibleProperty setEmpty(final EmptyEntity empty) {
        this.empty = empty;
        return this;
    }

    public OtherEntity getOther() {
        return other;
    }

    @Observable
    public UnionEntityWithInvisibleProperty setOther(final OtherEntity other) {
        this.other = other;
        return this;
    }

}
