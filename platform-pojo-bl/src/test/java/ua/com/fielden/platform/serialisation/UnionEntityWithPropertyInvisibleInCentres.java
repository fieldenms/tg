package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.entity.annotation.Title;

/// A union entity, one union property of which is invisible in entity centres only.
///
public class UnionEntityWithPropertyInvisibleInCentres extends AbstractUnionEntity {

    @IsProperty
    @Title("Open")
    private UnionMemberOpen open;

    @IsProperty
    @Title("Reserved")
    @Invisible(centreOnly = true)
    private UnionMemberReserved reserved;

    public UnionMemberOpen getOpen() {
        return open;
    }

    @Observable
    public UnionEntityWithPropertyInvisibleInCentres setOpen(final UnionMemberOpen open) {
        this.open = open;
        return this;
    }

    public UnionMemberReserved getReserved() {
        return reserved;
    }

    @Observable
    public UnionEntityWithPropertyInvisibleInCentres setReserved(final UnionMemberReserved reserved) {
        this.reserved = reserved;
        return this;
    }

}
