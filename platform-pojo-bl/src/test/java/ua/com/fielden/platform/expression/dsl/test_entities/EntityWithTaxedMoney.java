package ua.com.fielden.platform.expression.dsl.test_entities;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.types.Money;
import ua.com.fielden.platform.types.markers.IMoneyWithTaxAmountType;
import ua.com.fielden.platform.types.markers.ISimplyMoneyWithTaxAndExTaxAmountType;

/// A member of [UnionWithCommonProperties] with money that has several parts in the database.
/// Both of its common properties are persistent.
///
@KeyType(String.class)
@MapEntityTo
public class EntityWithTaxedMoney extends AbstractEntity<String> {

    @IsProperty
    @MapTo
    @PersistentType(userType = IMoneyWithTaxAmountType.class)
    private Money taxedPrice;

    @IsProperty
    @MapTo
    @PersistentType(userType = ISimplyMoneyWithTaxAndExTaxAmountType.class)
    private Money priceWithoutTotal;

    @IsProperty
    @MapTo
    private Integer persistentInBoth;

    @IsProperty
    @MapTo
    private Integer persistentInOne;

    public Money getTaxedPrice() {
        return taxedPrice;
    }

    @Observable
    public EntityWithTaxedMoney setTaxedPrice(final Money taxedPrice) {
        this.taxedPrice = taxedPrice;
        return this;
    }

    public Money getPriceWithoutTotal() {
        return priceWithoutTotal;
    }

    @Observable
    public EntityWithTaxedMoney setPriceWithoutTotal(final Money priceWithoutTotal) {
        this.priceWithoutTotal = priceWithoutTotal;
        return this;
    }

    public Integer getPersistentInBoth() {
        return persistentInBoth;
    }

    @Observable
    public EntityWithTaxedMoney setPersistentInBoth(final Integer persistentInBoth) {
        this.persistentInBoth = persistentInBoth;
        return this;
    }

    public Integer getPersistentInOne() {
        return persistentInOne;
    }

    @Observable
    public EntityWithTaxedMoney setPersistentInOne(final Integer persistentInOne) {
        this.persistentInOne = persistentInOne;
        return this;
    }

}
