package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.entity.annotation.Title;

/// A union entity whose members have common properties that they annotate with [Invisible] differently:
/// - `shared` is visible in both members;
/// - `mixed` is invisible in the second member only;
/// - `mixedInCentres` is invisible in entity centres only, in the second member only;
/// - `hidden` is invisible in both members.
///
/// The first member is the one that declares all but `hidden` as visible, as the annotations of a common property are looked up in the first member by default.
///
public class UnionEntityWithCommonProperties extends AbstractUnionEntity {

    @IsProperty
    @Title("Open")
    private UnionMemberOpen open;

    @IsProperty
    @Title("Reserved")
    private UnionMemberReserved reserved;

    public UnionMemberOpen getOpen() {
        return open;
    }

    @Observable
    public UnionEntityWithCommonProperties setOpen(final UnionMemberOpen open) {
        this.open = open;
        return this;
    }

    public UnionMemberReserved getReserved() {
        return reserved;
    }

    @Observable
    public UnionEntityWithCommonProperties setReserved(final UnionMemberReserved reserved) {
        this.reserved = reserved;
        return this;
    }

}
