package ua.com.fielden.platform.web_api;

import graphql.schema.GraphQLSchemaElement;
import graphql.schema.GraphQLType;
import graphql.schema.GraphQLTypeVisitor;
import graphql.util.TraversalControl;
import graphql.util.TraverserContext;
import org.junit.Test;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;

import static graphql.Scalars.GraphQLString;
import static graphql.schema.GraphQLList.list;
import static graphql.schema.GraphQLNonNull.nonNull;
import static graphql.schema.GraphQLTypeReference.typeRef;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static ua.com.fielden.platform.web_api.GraphQLCommon.unwrapNamedType;

public class GraphQLCommonTest {

    @Test
    public void named_type_unwraps_into_itself() {
        assertSame(GraphQLString, unwrapNamedType(GraphQLString));
        final var reference = typeRef("Person");
        assertSame(reference, unwrapNamedType(reference));
    }

    @Test
    public void unwrapNamedType_unwraps_all_layers() {
        assertSame(GraphQLString, unwrapNamedType(nonNull(list(nonNull(GraphQLString)))));
        final var reference = typeRef("Person");
        assertSame(reference, unwrapNamedType(list(reference)));
    }

    @Test
    public void unwrapNamedType_rejects_a_type_that_is_neither_wrapping_nor_named() {
        final var type = new GraphQLType() {
            @Override
            public TraversalControl accept(final TraverserContext<GraphQLSchemaElement> context, final GraphQLTypeVisitor visitor) {
                throw new UnsupportedOperationException();
            }

            @Override
            public GraphQLSchemaElement copy() {
                throw new UnsupportedOperationException();
            }
        };
        assertThrows(InvalidArgumentException.class, () -> unwrapNamedType(type));
        assertThrows(InvalidArgumentException.class, () -> unwrapNamedType(list(type)));
    }

}
