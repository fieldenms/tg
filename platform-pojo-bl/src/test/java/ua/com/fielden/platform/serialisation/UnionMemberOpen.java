package ua.com.fielden.platform.serialisation;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;

/// A member of [UnionEntityWithCommonProperties] that declares the common properties as visible ones, except for `hidden`.
///
@KeyType(String.class)
@KeyTitle("Key")
public class UnionMemberOpen extends AbstractEntity<String> {

    @IsProperty
    @MapTo
    @Title("Shared")
    private String shared;

    @IsProperty
    @MapTo
    @Title("Mixed")
    private String mixed;

    @IsProperty
    @MapTo
    @Title("Mixed In Centres")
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
    public UnionMemberOpen setShared(final String shared) {
        this.shared = shared;
        return this;
    }

    public String getMixed() {
        return mixed;
    }

    @Observable
    public UnionMemberOpen setMixed(final String mixed) {
        this.mixed = mixed;
        return this;
    }

    public String getMixedInCentres() {
        return mixedInCentres;
    }

    @Observable
    public UnionMemberOpen setMixedInCentres(final String mixedInCentres) {
        this.mixedInCentres = mixedInCentres;
        return this;
    }

    public String getHidden() {
        return hidden;
    }

    @Observable
    public UnionMemberOpen setHidden(final String hidden) {
        this.hidden = hidden;
        return this;
    }

}
