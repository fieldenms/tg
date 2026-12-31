package ua.com.fielden.platform.web.centre;

import org.joda.time.DateTime;
import org.junit.Test;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.entity.meta.PropertyDescriptor;
import ua.com.fielden.platform.sample.domain.TgCentreDiffSerialisationPersistentChild;
import ua.com.fielden.platform.types.Money;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Date;
import java.util.Map;

import static java.lang.System.currentTimeMillis;
import static java.math.RoundingMode.HALF_UP;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.entity_centre.mnemonics.DateRangePrefixEnum.NEXT;
import static ua.com.fielden.platform.entity_centre.mnemonics.DateRangePrefixEnum.PREV;
import static ua.com.fielden.platform.entity_centre.mnemonics.MnemonicEnum.MONTH;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.listOf;
import static ua.com.fielden.platform.utils.CollectionUtil.mapOf;
import static ua.com.fielden.platform.web.centre.CentreUpdater.MetaValueType.*;
import static ua.com.fielden.platform.web.centre.CentreUpdater.*;
import static ua.com.fielden.platform.web.utils.EntityResourceUtils.createMockNotFoundEntity;
import static ua.com.fielden.platform.web.utils.EntityResourceUtils.createNotFoundMockString;

/**
 * Unit tests for {@link CentreUpdater} API methods, particularly for
 * <p>
 * 1. {@link CentreUpdater#createDifferences(ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer, ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer, Class)}<br>
 * 2. {@link CentreUpdater#applyDifferences(ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer, Map, Class, ICompanionObjectFinder)}
 * 
 * @author TG Team
 *
 */
public class CentreUpdaterTest extends CentreUpdaterTestMixin {
    private static final BigDecimal ONE_AND_LITTLE = new BigDecimal(1.01).setScale(3, HALF_UP);
    private static final Money ONE_AND_LITTLE_MONEY = new Money(ONE_AND_LITTLE, Currency.getInstance("UAH"));
    private static final Date d2018_time = new DateTime(2018, 1, 1, 5, 6).toDate();
    private static final Date d2019_time = new DateTime(2019, 1, 1, 5, 6).toDate();
    private static final Date d2020 = new DateTime(2020, 1, 1, 0, 0).toDate();
    
    /////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////
    
    @Test
    public void no_mutations() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {}, createEmptyDifferences());
    }
    
    @Test
    public void mutate_2_the_same_values() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setOrNull(ROOT, "datePropDefault", true);
            centre.getFirstTick().setNot(ROOT, "datePropDefault", true);
            centre.getFirstTick().setExclusive(ROOT, "datePropDefault", true);
            centre.getFirstTick().setExclusive2(ROOT, "datePropDefault", true);
            centre.getFirstTick().setDatePrefix(ROOT, "datePropDefaultMnemonics", NEXT);
            centre.getFirstTick().setDateMnemonic(ROOT, "datePropDefaultMnemonics", MONTH);
            centre.getFirstTick().setAndBefore(ROOT, "datePropDefaultMnemonics", true);
            centre.getFirstTick().setValue(ROOT, "datePropDefault", d2018);
        }, createEmptyDifferences());
    }
    
    // missing value
    
    @Test
    public void missing_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setOrNull(ROOT, "dateProp", true), expectedDiffWithValue("dateProp", OR_NULL.name(), true));
    }
    
    @Test
    public void default_missing_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setOrNull(ROOT, "datePropDefault", null), expectedDiffWithValue("datePropDefault", OR_NULL.name(), null));
    }
    
    // negation
    
    @Test
    public void negation() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setNot(ROOT, "dateProp", true), expectedDiffWithValue("dateProp", NOT.name(), true));
    }
    
    @Test
    public void default_negation() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setNot(ROOT, "datePropDefault", null), expectedDiffWithValue("datePropDefault", NOT.name(), null));
    }
    
    // OR condition group
    
    @Test
    public void or_condition_group() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setOrGroup(ROOT, "dateProp", 1), expectedDiffWithValue("dateProp", OR_GROUP.name(), 1));
    }
    
    // exclusiveness
    
    @Test
    public void left_exclusive() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setExclusive(ROOT, "dateProp", true), expectedDiffWithValue("dateProp", EXCLUSIVE.name(), true));
    }
    
    @Test
    public void default_left_exclusive() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setExclusive(ROOT, "datePropDefault", null), expectedDiffWithValue("datePropDefault", EXCLUSIVE.name(), null));
    }
    
    @Test
    public void right_exclusive() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setExclusive2(ROOT, "dateProp", true), expectedDiffWithValue("dateProp", EXCLUSIVE2.name(), true));
    }
    
    @Test
    public void default_right_exclusive() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setExclusive2(ROOT, "datePropDefault", null), expectedDiffWithValue("datePropDefault", EXCLUSIVE2.name(), null));
    }
    
    // date prefixes and mnemonics
    
    @Test
    public void date_prefix_and_mnemonic() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setDatePrefix(ROOT, "dateProp", PREV);
            centre.getFirstTick().setDateMnemonic(ROOT, "dateProp", MONTH);
        }, expectedDiffWithValues("dateProp", t2(DATE_PREFIX.name(), PREV.name()), t2(DATE_MNEMONIC.name(), MONTH.name())));
    }
    
    @Test
    public void default_date_prefix_and_mnemonic_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setDatePrefix(ROOT, "datePropDefaultMnemonics", null);
            centre.getFirstTick().setDateMnemonic(ROOT, "datePropDefaultMnemonics", null);
        }, expectedDiffWithValues("datePropDefaultMnemonics", t2(DATE_PREFIX.name(), null), t2(DATE_MNEMONIC.name(), null)));
    }
    
    @Test
    public void default_date_prefix_and_mnemonic_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setDatePrefix(ROOT, "datePropDefaultMnemonics", PREV); // previous value: NEXT MONTH AND BEFORE 
        }, expectedDiffWithValue("datePropDefaultMnemonics", DATE_PREFIX.name(), PREV.name())); // new value: PREV MONTH AND BEFORE 
    }
    
    // date "and before"
    
    @Test
    public void date_AND_BEFORE_2_true() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setDatePrefix(ROOT, "dateProp", PREV);
            centre.getFirstTick().setDateMnemonic(ROOT, "dateProp", MONTH);
            centre.getFirstTick().setAndBefore(ROOT, "dateProp", true);
        }, expectedDiffWithValues("dateProp", t2(DATE_PREFIX.name(), PREV.name()), t2(DATE_MNEMONIC.name(), MONTH.name()), t2(AND_BEFORE.name(), true)));
    }
    
    @Test
    public void date_AND_BEFORE_2_false() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setDatePrefix(ROOT, "dateProp", PREV);
            centre.getFirstTick().setDateMnemonic(ROOT, "dateProp", MONTH);
            centre.getFirstTick().setAndBefore(ROOT, "dateProp", false);
        }, expectedDiffWithValues("dateProp", t2(DATE_PREFIX.name(), PREV.name()), t2(DATE_MNEMONIC.name(), MONTH.name()), t2(AND_BEFORE.name(), false)));
    }
    
    @Test
    public void default_date_AND_BEFORE_2_false() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setAndBefore(ROOT, "datePropDefaultMnemonics", false); // previous value: NEXT MONTH AND BEFORE 
        }, expectedDiffWithValue("datePropDefaultMnemonics", AND_BEFORE.name(), false)); // new value: NEXT MONTH AND AFTER
    }
    
    @Test
    public void default_date_AND_BEFORE_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> {
            centre.getFirstTick().setAndBefore(ROOT, "datePropDefaultMnemonics", null); // previous value: NEXT MONTH AND BEFORE 
        }, expectedDiffWithValue("datePropDefaultMnemonics", AND_BEFORE.name(), null)); // new value: NEXT MONTH
    }
    
    // date values
    
    @Test
    public void left_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "dateProp", d2018), expectedDiffWithValue("dateProp", VALUE.name(), Long.toString(d2018.getTime())));
    }
    
    @Test
    public void default_left_date_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropDefault", null), expectedDiffWithValue("datePropDefault", VALUE.name(), null));
    }
    
    @Test
    public void default_left_date_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropDefault", d2019), expectedDiffWithValue("datePropDefault", VALUE.name(), Long.toString(d2019.getTime())));
    }
    
    @Test
    public void left_crit_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropCrit", d2018), expectedDiffWithValue("datePropCrit", VALUE.name(), Long.toString(d2018.getTime())));
    }
    
    @Test
    public void crit_single_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropCritSingle", d2018), expectedDiffWithValue("datePropCritSingle", VALUE.name(), Long.toString(d2018.getTime())));
    }
    
    @Test
    public void left_UTC_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropUtc", d2018), expectedDiffWithValue("datePropUtc", VALUE.name(), Long.toString(d2018.getTime())));
    }
    
    @Test
    public void left_dateOnly_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropDateOnly", d2018), expectedDiffWithValue("datePropDateOnly", VALUE.name(), Long.toString(d2018.getTime())));
    }
    
    @Test
    public void left_timeOnly_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "datePropTimeOnly", d2018_time), expectedDiffWithValue("datePropTimeOnly", VALUE.name(), Long.toString(d2018_time.getTime())));
    }
    
    @Test
    public void right_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "dateProp", d2018), expectedDiffWithValue("dateProp", VALUE2.name(), Long.toString(d2018.getTime())));
    }
    
    @Test
    public void default_right_date_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "datePropDefault", null), expectedDiffWithValue("datePropDefault", VALUE2.name(), null));
    }
    
    @Test
    public void default_right_date_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "datePropDefault", d2020), expectedDiffWithValue("datePropDefault", VALUE2.name(), Long.toString(d2020.getTime())));
    }
    
    @Test
    public void right_crit_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "datePropCrit", d2019), expectedDiffWithValue("datePropCrit", VALUE2.name(), Long.toString(d2019.getTime())));
    }
    
    @Test
    public void right_UTC_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "datePropUtc", d2019), expectedDiffWithValue("datePropUtc", VALUE2.name(), Long.toString(d2019.getTime())));
    }
    
    @Test
    public void right_dateOnly_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "datePropDateOnly", d2019), expectedDiffWithValue("datePropDateOnly", VALUE2.name(), Long.toString(d2019.getTime())));
    }
    
    @Test
    public void right_timeOnly_date_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "datePropTimeOnly", d2019_time), expectedDiffWithValue("datePropTimeOnly", VALUE2.name(), Long.toString(d2019_time.getTime())));
    }
    
    // please note that DateTime-typed properties is not used in practice and thus will not be tested and supported (however, see EntityWithDateTimeProp / WorkbookExporterTest and EntityWithRangeProperties for [perhaps] artificial examples of such properties)
    
    // entity values
    
    @Test
    public void entity_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "entityProp", listOf("A*", "*B")), expectedDiffWithValue("entityProp", VALUE.name(), listOf("A*", "*B")));
    }
    
    @Test
    public void default_entity_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "entityPropDefault", listOf()), expectedDiffWithValue("entityPropDefault", VALUE.name(), listOf()));
    }
    
    @Test
    public void default_entity_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "entityPropDefault", listOf("A*", "*B")), expectedDiffWithValue("entityPropDefault", VALUE.name(), listOf("A*", "*B")));
    }
    
    @Test
    public void crit_entity_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "entityPropCrit", listOf("A*", "*B")), expectedDiffWithValue("entityPropCrit", VALUE.name(), listOf("A*", "*B")));
    }
    
    @Test
    public void propertyDescriptor_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "propertyDescriptorProp", listOf("A*", "*B")), expectedDiffWithValue("propertyDescriptorProp", VALUE.name(), listOf("A*", "*B")));
    }
    
    @Test
    public void crit_propertyDescriptor_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "propertyDescriptorPropCrit", listOf("A*", "*B")), expectedDiffWithValue("propertyDescriptorPropCrit", VALUE.name(), listOf("A*", "*B")));
    }
    
    @Test
    public void crit_single_propertyDescriptor_value() {
        final PropertyDescriptor<TgCentreDiffSerialisationPersistentChild> propertyVal = new PropertyDescriptor<>(TgCentreDiffSerialisationPersistentChild.class, "stringProp");
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "propertyDescriptorPropCritSingle", propertyVal), expectedDiffWithValue("propertyDescriptorPropCritSingle", VALUE.name(), propertyVal.toString()));
    }
    
    @Test
    public void crit_single_propertyDescriptor_value_notFound() {
        final PropertyDescriptor<TgCentreDiffSerialisationPersistentChild> propertyVal = (PropertyDescriptor<TgCentreDiffSerialisationPersistentChild>) createMockNotFoundEntity(PropertyDescriptor.class, "UNKNOWN");
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "propertyDescriptorPropCritSingle", propertyVal), expectedDiffWithValue("propertyDescriptorPropCritSingle", VALUE.name(), createNotFoundMockString("UNKNOWN")));
    }
    
    // string values
    
    @Test
    public void string_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "stringProp", "A*,*B"), expectedDiffWithValue("stringProp", VALUE.name(), "A*,*B"));
    }
    
    @Test
    public void default_string_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "stringPropDefault", null), expectedDiffWithValue("stringPropDefault", VALUE.name(), null));
    }
    
    @Test
    public void default_string_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "stringPropDefault", "A*,*B"), expectedDiffWithValue("stringPropDefault", VALUE.name(), "A*,*B"));
    }
    
    @Test
    public void crit_string_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "stringPropCrit", "A*,*B"), expectedDiffWithValue("stringPropCrit", VALUE.name(), "A*,*B"));
    }
    
    @Test
    public void crit_single_string_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "stringPropCritSingle", "VAL"), expectedDiffWithValue("stringPropCritSingle", VALUE.name(), "VAL"));
    }
    
    // boolean values
    
    @Test
    public void left_boolean_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "booleanProp", false), expectedDiffWithValue("booleanProp", VALUE.name(), false));
    }
    
    @Test
    public void default_left_boolean_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "booleanPropDefault", true), expectedDiffWithValue("booleanPropDefault", VALUE.name(), true));
    }
    
    @Test
    public void crit_left_boolean_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "booleanPropCrit", false), expectedDiffWithValue("booleanPropCrit", VALUE.name(), false));
    }
    
    @Test
    public void crit_single_boolean_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "booleanPropCritSingle", false), expectedDiffWithValue("booleanPropCritSingle", VALUE.name(), false));
    }
    
    @Test
    public void right_boolean_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "booleanProp", false), expectedDiffWithValue("booleanProp", VALUE2.name(), false));
    }
    
    @Test
    public void default_right_boolean_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "booleanPropDefault", true), expectedDiffWithValue("booleanPropDefault", VALUE2.name(), true));
    }
    
    @Test
    public void crit_right_boolean_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "booleanPropCrit", false), expectedDiffWithValue("booleanPropCrit", VALUE2.name(), false));
    }
    
    // integer values
    
    @Test
    public void left_integer_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", 0), expectedDiffWithValue("integerProp", VALUE.name(), "0"));
    }
    
    @Test
    public void default_left_integer_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerPropDefault", null), expectedDiffWithValue("integerPropDefault", VALUE.name(), null));
    }
    
    @Test
    public void default_left_integer_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerPropDefault", 1), expectedDiffWithValue("integerPropDefault", VALUE.name(), "1"));
    }
    
    @Test
    public void left_crit_integer_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerPropCrit", 0), expectedDiffWithValue("integerPropCrit", VALUE.name(), "0"));
    }
    
    @Test
    public void crit_single_integer_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerPropCritSingle", 0), expectedDiffWithValue("integerPropCritSingle", VALUE.name(), "0"));
    }
    
    @Test
    public void right_integer_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "integerProp", 0), expectedDiffWithValue("integerProp", VALUE2.name(), "0"));
    }
    
    @Test
    public void default_right_integer_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "integerPropDefault", null), expectedDiffWithValue("integerPropDefault", VALUE2.name(), null));
    }
    
    @Test
    public void default_right_integer_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "integerPropDefault", 1), expectedDiffWithValue("integerPropDefault", VALUE2.name(), "1"));
    }
    
    @Test
    public void right_crit_integer_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "integerPropCrit", 0), expectedDiffWithValue("integerPropCrit", VALUE2.name(), "0"));
    }
    
    @Test
    public void left_integer_value_byte() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", 127), expectedDiffWithValue("integerProp", VALUE.name(), "127"));
    }
    
    @Test
    public void left_integer_value_byte_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", -127), expectedDiffWithValue("integerProp", VALUE.name(), "-127"));
    }
    
    @Test
    public void left_integer_value_short() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", 32767), expectedDiffWithValue("integerProp", VALUE.name(), "32767"));
    }
    
    @Test
    public void left_integer_value_short_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", -32768), expectedDiffWithValue("integerProp", VALUE.name(), "-32768"));
    }
    
    @Test
    public void left_integer_value_int() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", 2147483647), expectedDiffWithValue("integerProp", VALUE.name(), "2147483647"));
    }
    
    @Test
    public void left_integer_value_int_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", -2147483648), expectedDiffWithValue("integerProp", VALUE.name(), "-2147483648"));
    }
    
    @Test
    public void left_integer_value_primitive() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "integerProp", 32767), expectedDiffWithValue("integerProp", VALUE.name(), "32767"));
    }
    
    // long values
    
    @Test
    public void left_long_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", 0L), expectedDiffWithValue("longProp", VALUE.name(), "0"));
    }
    
    @Test
    public void default_left_long_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longPropDefault", null), expectedDiffWithValue("longPropDefault", VALUE.name(), null));
    }
    
    @Test
    public void default_left_long_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longPropDefault", 1L), expectedDiffWithValue("longPropDefault", VALUE.name(), "1"));
    }
    
    @Test
    public void left_crit_long_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longPropCrit", 0L), expectedDiffWithValue("longPropCrit", VALUE.name(), "0"));
    }
    
    @Test
    public void crit_single_long_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longPropCritSingle", 0L), expectedDiffWithValue("longPropCritSingle", VALUE.name(), "0"));
    }
    
    @Test
    public void right_long_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "longProp", 0L), expectedDiffWithValue("longProp", VALUE2.name(), "0"));
    }
    
    @Test
    public void default_right_long_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "longPropDefault", null), expectedDiffWithValue("longPropDefault", VALUE2.name(), null));
    }
    
    @Test
    public void default_right_long_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "longPropDefault", 1L), expectedDiffWithValue("longPropDefault", VALUE2.name(), "1"));
    }
    
    @Test
    public void right_crit_long_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "longPropCrit", 0L), expectedDiffWithValue("longPropCrit", VALUE2.name(), "0"));
    }
    
    @Test
    public void left_long_value_byte() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", 127L), expectedDiffWithValue("longProp", VALUE.name(), "127"));
    }
    
    @Test
    public void left_long_value_byte_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", -127L), expectedDiffWithValue("longProp", VALUE.name(), "-127"));
    }
    
    @Test
    public void left_long_value_short() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", 32767L), expectedDiffWithValue("longProp", VALUE.name(), "32767"));
    }
    
    @Test
    public void left_long_value_short_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", -32768L), expectedDiffWithValue("longProp", VALUE.name(), "-32768"));
    }
    
    @Test
    public void left_long_value_int() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", 2147483647L), expectedDiffWithValue("longProp", VALUE.name(), "2147483647"));
    }
    
    @Test
    public void left_long_value_int_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", -2147483648L), expectedDiffWithValue("longProp", VALUE.name(), "-2147483648"));
    }
    
    @Test
    public void left_long_value_long() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", 9223372036854775807L), expectedDiffWithValue("longProp", VALUE.name(), "9223372036854775807"));
    }
    
    @Test
    public void left_long_value_long_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", -9223372036854775808L), expectedDiffWithValue("longProp", VALUE.name(), "-9223372036854775808"));
    }
    
    @Test
    public void left_long_value_primitive() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "longProp", 32767L), expectedDiffWithValue("longProp", VALUE.name(), "32767"));
    }
    
    // big decimal values
    
    @Test
    public void left_bigDecimal_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "1.010"));
    }
    
    @Test
    public void default_left_bigDecimal_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalPropDefault", null), expectedDiffWithValue("bigDecimalPropDefault", VALUE.name(), null));
    }
    
    @Test
    public void default_left_bigDecimal_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalPropDefault", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalPropDefault", VALUE.name(), "1.010"));
    }
    
    @Test
    public void left_crit_bigDecimal_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalPropCrit", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalPropCrit", VALUE.name(), "1.010"));
    }
    
    @Test
    public void crit_single_bigDecimal_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalPropCritSingle", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalPropCritSingle", VALUE.name(), "1.010"));
    }
    
    @Test
    public void right_bigDecimal_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "bigDecimalProp", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalProp", VALUE2.name(), "1.010"));
    }
    
    @Test
    public void default_right_bigDecimal_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "bigDecimalPropDefault", null), expectedDiffWithValue("bigDecimalPropDefault", VALUE2.name(), null));
    }
    
    @Test
    public void default_right_bigDecimal_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "bigDecimalPropDefault", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalPropDefault", VALUE2.name(), "1.010"));
    }
    
    @Test
    public void right_crit_bigDecimal_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "bigDecimalPropCrit", ONE_AND_LITTLE), expectedDiffWithValue("bigDecimalPropCrit", VALUE2.name(), "1.010"));
    }
    
    @Test
    public void left_bigDecimal_value_byte() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(127)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "127"));
    }
    
    @Test
    public void left_bigDecimal_value_byte_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(-127)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "-127"));
    }
    
    @Test
    public void left_bigDecimal_value_short() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(32767)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "32767"));
    }
    
    @Test
    public void left_bigDecimal_value_short_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(-32768)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "-32768"));
    }
    
    @Test
    public void left_bigDecimal_value_int() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(2147483647)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "2147483647"));
    }
    
    @Test
    public void left_bigDecimal_value_int_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(-2147483648)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "-2147483648"));
    }
    
    @Test
    public void left_bigDecimal_value_long() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(9223372036854775807L)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "9223372036854775807"));
    }
    
    @Test
    public void left_bigDecimal_value_long_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal(-9223372036854775808L)), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "-9223372036854775808"));
    }
    
    @Test
    public void left_bigDecimal_value_bigDecimal() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal("2222222222222222222222222.100200")), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "2222222222222222222222222.100200"));
    }
    
    @Test
    public void left_bigDecimal_value_bigDecimal_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "bigDecimalProp", new BigDecimal("-2222222222222222222222222.100200")), expectedDiffWithValue("bigDecimalProp", VALUE.name(), "-2222222222222222222222222.100200"));
    }
    
    // money values (please remember that inner representation of Money.amount is 4-scaled BigDecimal)
    
    @Test
    public void left_money_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void default_left_money_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyPropDefault", null), expectedDiffWithValue("moneyPropDefault", VALUE.name(), null));
    }
    
    @Test
    public void default_left_money_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyPropDefault", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyPropDefault", VALUE.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_crit_money_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyPropCrit", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyPropCrit", VALUE.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void crit_single_money_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyPropCritSingle", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyPropCritSingle", VALUE.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void right_money_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "moneyProp", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyProp", VALUE2.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void default_right_money_value_2_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "moneyPropDefault", null), expectedDiffWithValue("moneyPropDefault", VALUE2.name(), null));
    }
    
    @Test
    public void default_right_money_value_2_non_empty() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "moneyPropDefault", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyPropDefault", VALUE2.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void right_crit_money_value() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue2(ROOT, "moneyPropCrit", ONE_AND_LITTLE_MONEY), expectedDiffWithValue("moneyPropCrit", VALUE2.name(), mapOf(t2("amount", "1.0100"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_byte() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(127), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "127.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_byte_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(-127), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "-127.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_short() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(32767), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "32767.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_short_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(-32768), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "-32768.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_int() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(2147483647), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "2147483647.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_int_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(-2147483648), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "-2147483648.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_long() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(9223372036854775807L), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "9223372036854775807.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_long_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal(-9223372036854775808L), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "-9223372036854775808.0000"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_bigDecimal() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal("2222222222222222222222222.100200"), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "2222222222222222222222222.1002"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_bigDecimal_negative() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal("-2222222222222222222222222.100200"), Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "-2222222222222222222222222.1002"), t2("currency", "UAH"))));
    }
    
    @Test
    public void left_money_value_with_taxPercent() {
        testDiffCreationAndApplication(CentreUpdaterTest::create, centre -> centre.getFirstTick().setValue(ROOT, "moneyProp", new Money(new BigDecimal("3.1002"), 20, Currency.getInstance("UAH"))), expectedDiffWithValue("moneyProp", VALUE.name(), mapOf(t2("amount", "3.1002"), t2("taxPercent", "20"), t2("currency", "UAH"))));
    }

    // dynamic-column overrides — discriminator on DYNAMIC_LAST_SEEN

    /// `DYNAMIC_LAST_SEEN` in the diff entry marks the row as a dynamic-column override.
    /// `applyDifferences` must route `WIDTH`, `GROW_FACTOR` and `DYNAMIC_LAST_SEEN` into the dynamic maps for keys that are not in `checkedProperties`.
    ///
    @Test
    public void applyDifferences_routes_dynamic_when_DYNAMIC_LAST_SEEN_present() {
        final var diff = createEmptyDifferences();
        propDiff("20260315_01", diff).put(WIDTH.name(), 150);
        propDiff("20260315_01", diff).put(GROW_FACTOR.name(), 0);
        propDiff("20260315_01", diff).put(DYNAMIC_LAST_SEEN.name(), 1_700_000_000_000L);

        final var centre = create();
        applyDifferences(centre, diff, ROOT, null /* companionFinder — not needed without first-tick VALUE entries */);

        assertEquals(of(150), centre.getSecondTick().getDynamicWidth(ROOT, "20260315_01"));
        assertEquals(of(0), centre.getSecondTick().getDynamicGrowFactor(ROOT, "20260315_01"));
        assertEquals(of(1_700_000_000_000L), centre.getSecondTick().getDynamicLastSeen(ROOT, "20260315_01"));
    }

    /// `applyDifferences` keeps `DYNAMIC_LAST_SEEN` between the epoch and the current time.
    /// A PREVIOUSLY_RUN diff string comes from the client, so `DYNAMIC_LAST_SEEN` may be any number.
    /// The eviction sweep of `CriteriaResource` counts whole days since it, which overflows for values far from the current time.
    ///
    @Test
    public void applyDifferences_keeps_DYNAMIC_LAST_SEEN_between_the_epoch_and_the_current_time() {
        final var diff = createEmptyDifferences();
        propDiff("20260315_01", diff).put(DYNAMIC_LAST_SEEN.name(), Long.MAX_VALUE);
        propDiff("20260315_02", diff).put(DYNAMIC_LAST_SEEN.name(), Long.MIN_VALUE);

        final var centre = create();
        final var millisBefore = currentTimeMillis();
        applyDifferences(centre, diff, ROOT, null);
        final var millisAfter = currentTimeMillis();

        final long futureLastSeen = centre.getSecondTick().getDynamicLastSeen(ROOT, "20260315_01").orElseThrow();
        assertTrue("A future value must become the current time, but was [%s].".formatted(futureLastSeen), millisBefore <= futureLastSeen && futureLastSeen <= millisAfter);
        assertEquals(of(0L), centre.getSecondTick().getDynamicLastSeen(ROOT, "20260315_02"));
    }

    /// Without `DYNAMIC_LAST_SEEN`, a diff entry for a non-checked key is treated as a genuinely-disappeared / legacy static property.
    /// `WIDTH` and `GROW_FACTOR` are warn-and-dropped, the in-memory state stays empty.
    /// The next `createDifferences` re-emits nothing for that key — the diff self-cleans.
    ///
    @Test
    public void applyDifferences_warns_and_drops_when_DYNAMIC_LAST_SEEN_absent_and_self_cleans_diff() {
        final var diff = createEmptyDifferences();
        propDiff("disappeared", diff).put(WIDTH.name(), 150);
        propDiff("disappeared", diff).put(GROW_FACTOR.name(), 0);

        final var centre = create();
        applyDifferences(centre, diff, ROOT, null);

        // Dynamic maps remain empty — width/growFactor were warned-and-dropped (no DYNAMIC_LAST_SEEN signal).
        assertEquals(empty(), centre.getSecondTick().getDynamicWidth(ROOT, "disappeared"));
        assertEquals(empty(), centre.getSecondTick().getDynamicGrowFactor(ROOT, "disappeared"));

        // A subsequent `createDifferences` against the default centre produces no entry for `disappeared` — diff self-cleans on next commit.
        final var newDiff = createDifferences(centre, create(), ROOT);
        assertEquals(createEmptyDifferences(), newDiff);
    }

}