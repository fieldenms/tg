package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;

/// A member of [UnionEntityWithCommonProperties] that declares common properties `mixed` and `hidden` as invisible, and `mixedInCentres` as invisible in entity centres only.
///
@KeyType(String.class)
@KeyTitle("Key")
public class UnionMemberReserved extends AbstractEntity<String> {

    @IsProperty
    @MapTo
    @Title("Shared")
    private String shared;

    @IsProperty
    @MapTo
    @Title("Mixed")
    @Invisible
    private String mixed;

    @IsProperty
    @MapTo
    @Title("Mixed In Centres")
    @Invisible(centreOnly = true)
    private String mixedInCentres;

    @IsProperty
    @MapTo
    @Title("Hidden")
    @Invisible
    private String hidden;

    public String getShared() {
        return shared;
    }

    @Observable
    public UnionMemberReserved setShared(final String shared) {
        this.shared = shared;
        return this;
    }

    public String getMixed() {
        return mixed;
    }

    @Observable
    public UnionMemberReserved setMixed(final String mixed) {
        this.mixed = mixed;
        return this;
    }

    public String getMixedInCentres() {
        return mixedInCentres;
    }

    @Observable
    public UnionMemberReserved setMixedInCentres(final String mixedInCentres) {
        this.mixedInCentres = mixedInCentres;
        return this;
    }

    public String getHidden() {
        return hidden;
    }

    @Observable
    public UnionMemberReserved setHidden(final String hidden) {
        this.hidden = hidden;
        return this;
    }

}
