package ua.com.fielden.platform.domaintree.impl;

import org.junit.Test;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.serialisation.EntityWithUnionOfCommonProperties;
import ua.com.fielden.platform.serialisation.UnionEntityWithCommonProperties;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.domaintree.impl.AbstractDomainTreeRepresentation.isExcluded;

/// Tests of the exclusion of common properties of a union entity from entity centres and the Web API, which share one rule ([AbstractDomainTreeRepresentation#isExcluded(Class, String)]).
///
/// A common property is read from the active entity of a union entity, which may be of any member type.
/// Hence, a common property that any of the union members annotates with [Invisible] is excluded, in either form of the annotation.
/// The first member of [UnionEntityWithCommonProperties] is the one that declares the properties in question without the annotation.
///
public class UnionCommonPropertiesExclusionTest {

    @Test
    public void common_property_that_is_not_invisible_in_any_union_member_is_not_excluded() {
        assertFalse(isExcluded(UnionEntityWithCommonProperties.class, "shared"));
        assertFalse(isExcluded(EntityWithUnionOfCommonProperties.class, "union.shared"));
    }

    @Test
    public void common_property_that_is_invisible_in_all_union_members_is_excluded() {
        assertTrue(isExcluded(UnionEntityWithCommonProperties.class, "hidden"));
        assertTrue(isExcluded(EntityWithUnionOfCommonProperties.class, "union.hidden"));
    }

    @Test
    public void common_property_that_is_invisible_in_a_union_member_other_than_the_first_is_excluded() {
        assertTrue(isExcluded(UnionEntityWithCommonProperties.class, "mixed"));
        assertTrue(isExcluded(EntityWithUnionOfCommonProperties.class, "union.mixed"));
    }

    @Test
    public void common_property_that_is_invisible_in_centres_only_in_a_union_member_other_than_the_first_is_excluded() {
        assertTrue(isExcluded(UnionEntityWithCommonProperties.class, "mixedInCentres"));
        assertTrue(isExcluded(EntityWithUnionOfCommonProperties.class, "union.mixedInCentres"));
    }

    /// A property that is reached through a union member, rather than as a common property, is that of the member.
    ///
    @Test
    public void property_of_a_union_member_is_excluded_as_that_member_declares_it() {
        assertFalse(isExcluded(EntityWithUnionOfCommonProperties.class, "union.open.mixed"));
        assertTrue(isExcluded(EntityWithUnionOfCommonProperties.class, "union.reserved.mixed"));
        assertFalse(isExcluded(EntityWithUnionOfCommonProperties.class, "union.reserved.shared"));
    }

}
