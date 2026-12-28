package ua.com.fielden.platform.web_api;

import graphql.PublicApi;
import graphql.schema.*;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.query.EntityAggregates;

import java.util.function.Supplier;

import static graphql.Assert.assertNotNull;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;

/// This is a default [DataFetcher] used in TG Web API implementation.
/// It extends the default [PropertyDataFetcher] with entity-specific handling.
/// When the source is an entity, the property is accessed via [AbstractEntity#get], except for `id` of [EntityAggregates], which is accessed via [EntityAggregates#getId].
///
/// For a root GraphQL field fetcher, that actually fetches a complete data graph using EQL, see [RootEntityFetcher].
///
@PublicApi
public class GraphQLPropertyDataFetcher<T> extends PropertyDataFetcher<T> {

    public GraphQLPropertyDataFetcher(final String propertyName) {
        super(assertNotNull(propertyName));
    }

    /// Creates a data fetcher for the specified property.
    ///
    public static <T> GraphQLPropertyDataFetcher<T> fetching(String propertyName) {
        return new GraphQLPropertyDataFetcher<>(propertyName);
    }

    /// [PropertyDataFetcher] implements [LightDataFetcher], and the execution engine calls this overload rather than [#get(DataFetchingEnvironment)],
    /// which exists to avoid materialising a [DataFetchingEnvironment] for a simple property access.
    ///
    @Override
    public T get(
            final GraphQLFieldDefinition fieldDefinition,
            final Object sourceObject,
            final Supplier<DataFetchingEnvironment> environmentSupplier)
            throws Exception
    {
        return switch (sourceObject) {
            // `EntityAggregates.get` may return `id` of an entity among the aggregates.
            case EntityAggregates aggregates when ID.equals(getPropertyName()) -> (T) aggregates.getId();
            case AbstractEntity<?> entity -> entity.get(getPropertyName());
            case null, default -> super.get(fieldDefinition, sourceObject, environmentSupplier);
        };
    }

}
