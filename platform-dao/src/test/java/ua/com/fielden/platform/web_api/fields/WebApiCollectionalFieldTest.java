package ua.com.fielden.platform.web_api.fields;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static ua.com.fielden.platform.types.tuples.T2.t2;
import static ua.com.fielden.platform.utils.CollectionUtil.linkedMapOf;
import static ua.com.fielden.platform.utils.CollectionUtil.listOf;
import static ua.com.fielden.platform.web_api.RootEntityUtils.ERR_ORDER_UNDER_COLLECTIONAL;
import static ua.com.fielden.platform.web_api.WebApiUtils.data;
import static ua.com.fielden.platform.web_api.WebApiUtils.errors;
import static ua.com.fielden.platform.web_api.WebApiUtils.input;
import static ua.com.fielden.platform.web_api.WebApiUtils.result;

import java.util.Map;

import org.junit.Test;

import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.web_api.IWebApi;

/// Test for GraphQL Web API implementation for collectional fields.
///
public class WebApiCollectionalFieldTest extends AbstractDaoTestCase {
    private final IWebApi webApi = getInstance(IWebApi.class);
    
    @Test
    public void collectional_associations_works() {
        final Map<String, Object> result = webApi.execute(input("{user{key activeRoles{userRole{key}}}}"));
        
        assertTrue(errors(result).isEmpty());
        assertEquals(result(linkedMapOf(
            t2("user", listOf(
                linkedMapOf(
                    t2("key", "UNIT_TEST_USER"),
                    t2("activeRoles", listOf(
                        linkedMapOf(t2("userRole", 
                            linkedMapOf(t2("key", "UNIT_TEST_ROLE"))
                        ))
                    ))
                )
            ))
        )), result);
    }

    @Test
    public void order_under_a_collectional_property_is_rejected_at_any_depth() {
        assertTrue(errors(webApi.execute(input("{user{key activeRoles{userRole{key}}}}"))).isEmpty());

        assertOrderUnderCollectionalRejected("{user{key activeRoles{userRole(order: ASC_1){key}}}}", "activeRoles.userRole");
        assertOrderUnderCollectionalRejected("{user{key activeRoles{userRole{key(order: ASC_1)}}}}", "activeRoles.userRole.key");
    }

    @Test
    public void null_order_under_a_collectional_property_is_accepted() {
        assertTrue(errors(webApi.execute(input("{user{key activeRoles{userRole{key(order: null)}}}}"))).isEmpty());
    }

    private void assertOrderUnderCollectionalRejected(final String query, final String orderedField) {
        final Map<String, Object> result = webApi.execute(input(query));

        assertThat(errors(result)).hasSize(1);
        assertThat(errors(result).getFirst().toString()).contains(ERR_ORDER_UNDER_COLLECTIONAL.formatted(orderedField, "activeRoles"));
        assertEquals(linkedMapOf(t2("user", null)), data(result));
    }

}