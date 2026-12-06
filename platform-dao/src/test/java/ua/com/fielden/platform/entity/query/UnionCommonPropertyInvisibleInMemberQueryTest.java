package ua.com.fielden.platform.entity.query;

import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.AbstractUnionEntity;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.sample.domain.TgUnion;
import ua.com.fielden.platform.sample.domain.TgUnionType1;
import ua.com.fielden.platform.sample.domain.TgUnionType2;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;

/// Tests of querying by a common property of a union entity that union members declare as invisible ([Invisible]).
///
/// Invisibility concerns clients: such a property is not sent to them, and is known to them as a common property only if no union member hides it.
/// For EQL it is a common property as any other, so that a query can refer to it through the union entity instead of identifying the active union property.
///
/// Common properties `commonInvisibleInUnion2` and `commonInvisible` of [TgUnion] are invisible in [TgUnionType2] only, and in both union members, respectively.
///
public class UnionCommonPropertyInvisibleInMemberQueryTest extends AbstractDaoTestCase {

    @Test
    public void invisible_common_properties_are_common_properties_of_a_union_entity() {
        assertThat(AbstractUnionEntity.commonProperties(TgUnion.class)).contains("common", "commonInvisibleInUnion2", "commonInvisible");
    }

    @Test
    public void union_entities_can_be_queried_by_a_common_property_that_is_invisible_in_one_union_member() {
        final var query = select(TgUnion.class).where().prop("commonInvisibleInUnion2").eq().val("X").model();
        final var unions = co(TgUnion.class).getAllEntities(from(query).with(fetchAll(TgUnion.class)).model());

        assertThat(unions).extracting(AbstractEntity::getKey).containsExactlyInAnyOrder("U1-X", "U2-X");
    }

    @Test
    public void union_entities_can_be_queried_by_a_common_property_that_is_invisible_in_all_union_members() {
        final var query = select(TgUnion.class).where().prop("commonInvisible").eq().val("B").model();
        final var unions = co(TgUnion.class).getAllEntities(from(query).with(fetchAll(TgUnion.class)).model());

        assertThat(unions).extracting(AbstractEntity::getKey).containsExactlyInAnyOrder("U1-Y", "U2-Y");
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        save(new_(TgUnionType1.class, "U1-X", "Union type 1 with X").setCommonInvisibleInUnion2("X").setCommonInvisible("A"));
        save(new_(TgUnionType1.class, "U1-Y", "Union type 1 with Y").setCommonInvisibleInUnion2("Y").setCommonInvisible("B"));
        save(new_(TgUnionType2.class, "U2-X", "Union type 2 with X").setCommonInvisibleInUnion2("X").setCommonInvisible("A"));
        save(new_(TgUnionType2.class, "U2-Y", "Union type 2 with Y").setCommonInvisibleInUnion2("Y").setCommonInvisible("B"));
    }

}
