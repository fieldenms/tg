package ua.com.fielden.platform.expression.dsl.test_entities;

import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.*;

/// A union entity with common properties that queries can use in both members or only in the first one.
///
public class UnionWithCommonProperties extends AbstractUnionEntity {

    @IsProperty
    @MapTo
    private EntityWithTaxedMoney taxed;

    @IsProperty
    @MapTo
    private EntityWithPlainProperty plain;

    public EntityWithTaxedMoney getTaxed() {
        return taxed;
    }

    @Observable
    public UnionWithCommonProperties setTaxed(final EntityWithTaxedMoney taxed) {
        this.taxed = taxed;
        return this;
    }

    public EntityWithPlainProperty getPlain() {
        return plain;
    }

    @Observable
    public UnionWithCommonProperties setPlain(final EntityWithPlainProperty plain) {
        this.plain = plain;
        return this;
    }

}
