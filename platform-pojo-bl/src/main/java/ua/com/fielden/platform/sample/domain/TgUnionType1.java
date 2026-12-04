package ua.com.fielden.platform.sample.domain;

import java.math.BigDecimal;

import ua.com.fielden.platform.entity.ActivatableAbstractEntity;
import ua.com.fielden.platform.entity.annotation.CompanionObject;
import ua.com.fielden.platform.entity.annotation.DescTitle;
import ua.com.fielden.platform.entity.annotation.EntityTitle;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.KeyTitle;
import ua.com.fielden.platform.entity.annotation.KeyType;
import ua.com.fielden.platform.entity.annotation.MapEntityTo;
import ua.com.fielden.platform.entity.annotation.MapTo;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.entity.annotation.Title;
import ua.com.fielden.platform.entity.annotation.mutator.BeforeChange;
import ua.com.fielden.platform.entity.annotation.mutator.Handler;
import ua.com.fielden.platform.entity.validation.ActivePropertyValidator;

/// First type from [TgUnion] types.
///
/// Properties `commonInvisibleInUnion2` and `commonInvisible` are common to both union types, which annotate them with `@Invisible` differently:
/// this type declares the first one as a visible property, and the second one as an invisible property.
///
@EntityTitle("TG Union Type 1")
@KeyType(String.class)
@KeyTitle("Key")
@DescTitle("Description") // desc property is present
@CompanionObject(TgUnionType1Co.class)
@MapEntityTo
public class TgUnionType1 extends ActivatableAbstractEntity<String> {

    @IsProperty
    @MapTo
    @Title("Common Property (from TgUnionType1)")
    private TgUnionCommonType common;

    @IsProperty
    @MapTo
    @Title(value = "Uncommon Property", desc = "Property with the same name but different types and thus should not be common.")
    private BigDecimal uncommon;

    @IsProperty
    @MapTo
    @Title(value = "Common Invisible In Union 2", desc = "A common property that TgUnionType2 declares as invisible, and TgUnionType1 as a visible one.")
    private String commonInvisibleInUnion2;

    @IsProperty
    @MapTo
    @Title(value = "Common Invisible", desc = "A common property that both TgUnionType1 and TgUnionType2 declare as invisible.")
    @Invisible
    private String commonInvisible;

    @IsProperty
    @MapTo
    @Title(value = "Active?", desc = "Designates whether an entity instance is active or not.")
    @BeforeChange(@Handler(ActivePropertyValidator.class))
    private boolean active;

    @Observable
    public TgUnionType1 setCommonInvisibleInUnion2(final String commonInvisibleInUnion2) {
        this.commonInvisibleInUnion2 = commonInvisibleInUnion2;
        return this;
    }

    public String getCommonInvisibleInUnion2() {
        return commonInvisibleInUnion2;
    }

    @Observable
    public TgUnionType1 setCommonInvisible(final String commonInvisible) {
        this.commonInvisible = commonInvisible;
        return this;
    }

    public String getCommonInvisible() {
        return commonInvisible;
    }

    @Override
    @Observable
    public TgUnionType1 setActive(final boolean active) {
        this.active = active;
        return this;
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Observable
    public TgUnionType1 setUncommon(final BigDecimal uncommon) {
        this.uncommon = uncommon;
        return this;
    }

    public BigDecimal getUncommon() {
        return uncommon;
    }

    @Observable
    public TgUnionType1 setCommon(final TgUnionCommonType common) {
        this.common = common;
        return this;
    }

    public TgUnionCommonType getCommon() {
        return common;
    }

}