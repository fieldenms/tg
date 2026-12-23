package ua.com.fielden.platform.web_api.fields;

import org.junit.Test;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.meta.IDomainMetadata;
import ua.com.fielden.platform.sample.domain.*;
import ua.com.fielden.platform.security.tokens.persistent._CanReadModel_Token;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.web_api.GraphQLCommon;
import ua.com.fielden.platform.web_api.IWebApi;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.entity.AbstractEntity.*;
import static ua.com.fielden.platform.entity.AbstractUnionEntity.unionProperties;
import static ua.com.fielden.platform.utils.EntityUtils.isSyntheticBasedOnPersistentEntityType;
import static ua.com.fielden.platform.utils.EntityUtils.isSyntheticEntityType;
import static ua.com.fielden.platform.web_api.WebApiUtils.*;

/// Test for the properties that have fields in the GraphQL type of an entity type:
/// the properties whose values a query retrieves, collectional properties and `id`, or the members of a union type.
///
public class WebApiRetrievablePropertyFieldTest extends AbstractDaoTestCase {

    private final IWebApi webApi = getInstance(IWebApi.class);
    private final IDomainMetadata domainMetadata = getInstance(IDomainMetadata.class);
    private final GraphQLCommon common = getInstance(GraphQLCommon.class);

    @Test
    public void a_property_of_a_persistent_type_that_is_neither_persistent_nor_calculated_has_no_field() {
        for (final var property : List.of("npProp", "competitor")) {
            assertThat(domainMetadata.forProperty(TgVehicleMake.class, property).isPlain())
                    .as("[TgVehicleMake.%s] is expected to be neither persistent nor calculated.", property)
                    .isTrue();
        }

        assertPropertiesHaveFields(TgVehicleMake.class, KEY, DESC, ID, VERSION);
        assertPropertiesHaveNoFields(TgVehicleMake.class, "npProp", "competitor");
    }

    @Test
    public void a_property_of_a_synthetic_type_that_its_models_do_not_yield_has_no_field() {
        assertThat(domainMetadata.forPropertyOpt(TgReVehicleModel.class, "noYieldIntProp"))
                .as("[TgReVehicleModel.noYieldIntProp] is expected to be a property.")
                .isPresent();

        assertPropertiesHaveFields(TgReVehicleModel.class, KEY, "intProp", VERSION);
        assertPropertiesHaveNoFields(TgReVehicleModel.class, "noYieldIntProp");
    }

    @Test
    public void version_of_a_synthetic_type_that_is_not_based_on_a_persistent_type_has_no_field() {
        assertThat(isSyntheticEntityType(TgPublishedYearly.class) && !isSyntheticBasedOnPersistentEntityType(TgPublishedYearly.class))
                .as("TgPublishedYearly is expected to be a synthetic type that is not based on a persistent type.")
                .isTrue();

        assertPropertiesHaveFields(TgPublishedYearly.class, KEY, "author", "qty");
        assertPropertiesHaveNoFields(TgPublishedYearly.class, VERSION);
    }

    @Test
    public void calculated_properties_have_fields() {
        for (final var property : List.of("calc0", "finDetails")) {
            assertThat(domainMetadata.forProperty(TgVehicle.class, property).isCalculated())
                    .as("[TgVehicle.%s] is expected to be calculated.", property)
                    .isTrue();
        }
        assertThat(domainMetadata.forProperty(TgReBogieWithHighLoad.class, "calculated").isCalculated())
                .as("[TgReBogieWithHighLoad.calculated] is expected to be calculated.")
                .isTrue();

        assertPropertiesHaveFields(TgVehicle.class, "calc0", "finDetails");
        assertPropertiesHaveFields(TgReBogieWithHighLoad.class, "calculated");
    }

    @Test
    public void collectional_properties_have_fields() {
        for (final var entityType : List.of(TgVehicle.class, TgReVehicleWithHighPrice.class)) {
            assertThat(domainMetadata.forProperty(entityType, "fuelUsages").type().isCollectional())
                    .as("[%s.fuelUsages] is expected to be collectional.", entityType.getSimpleName())
                    .isTrue();
            assertPropertiesHaveFields(entityType, "fuelUsages");
        }
    }

    @Test
    public void id_has_a_field_even_if_the_models_of_a_synthetic_type_do_not_yield_it() {
        assertPropertiesHaveFields(TgPublishedYearly.class, ID);

        final var result = webApi.execute(input("{tgPublishedYearly{id qty}}"));
        assertThat(errors(result)).isEmpty();
        assertThat((List<Map<String, Object>>) data(result).get("tgPublishedYearly"))
                .isNotEmpty()
                .allSatisfy(row -> assertThat(row).containsEntry(ID, null));
    }

    @Test
    public void ordering_by_id_conditions_on_it_and_aggregation_of_it_fail_if_the_models_of_a_synthetic_type_do_not_yield_it() {
        assertThat(fieldNames("TgPublishedYearly")).contains(ID);

        for (final var query : List.of("{tgPublishedYearly{qty id(order: ASC_1)}}",
                                       "{tgPublishedYearly(where: {cond: {id: {eq: 1}}}){qty}}",
                                       "{tgPublishedYearly_agg{groupBy{id} count}}")) {
            assertThat(errors(webApi.execute(input(query)))).as("Errors for [%s].", query).isNotEmpty();
        }
    }

    /// Field visibility leaves a user who may not read the model of a type with only field `id` of that type, so that the type is not left without fields.
    ///
    @Test
    public void id_is_the_only_visible_field_for_a_user_who_may_not_read_the_model_even_if_the_models_of_a_synthetic_type_do_not_yield_it() {
        runWithoutToken(_CanReadModel_Token.class, () -> {
            assertThat(fieldNames("TgPublishedYearly")).containsExactly(ID);
            assertThat(inputFieldNames(common.graphQlTypeNameForCondEntityCond(TgPublishedYearly.class))).containsExactly(ID);
        });
    }

    @Test
    public void a_union_type_has_fields_for_its_members() {
        final var members = unionProperties(TgBogieLocation.class).stream().map(Field::getName).toList();
        assertThat(members).isNotEmpty();

        assertThat(fieldNames("TgBogieLocation")).containsExactlyInAnyOrderElementsOf(members);
    }

    // : Utilities

    /// Asserts that each of `properties` has a field in the GraphQL type of `entityType`, and is described by `_entityType`.
    ///
    private void assertPropertiesHaveFields(final Class<? extends AbstractEntity<?>> entityType, final String... properties) {
        final var typeName = entityType.getSimpleName();
        assertThat(fieldNames(typeName)).as("Fields of [%s].", typeName).contains(properties);
        assertThat(describedPropertyNames(typeName)).as("Properties of [%s] described by _entityType.", typeName).contains(properties);
    }

    /// Asserts that none of `properties` has a field in the GraphQL type of `entityType` or in its property condition type, and none is described by `_entityType`.
    ///
    private void assertPropertiesHaveNoFields(final Class<? extends AbstractEntity<?>> entityType, final String... properties) {
        final var typeName = entityType.getSimpleName();
        assertThat(fieldNames(typeName)).as("Fields of [%s].", typeName).doesNotContain(properties);
        assertThat(inputFieldNames(common.graphQlTypeNameForCondEntityCond(entityType))).as("Input fields of the property condition type of [%s].", typeName).doesNotContain(properties);
        assertThat(describedPropertyNames(typeName)).as("Properties of [%s] described by _entityType.", typeName).doesNotContain(properties);
    }

    private List<String> fieldNames(final String typeName) {
        return namesOf(typeNamed(typeName).get("fields"));
    }

    private List<String> inputFieldNames(final String typeName) {
        return namesOf(typeNamed(typeName).get("inputFields"));
    }

    private Map<String, Object> typeNamed(final String typeName) {
        final var result = webApi.execute(input("{__type(name: \"%s\"){fields{name} inputFields{name}}}".formatted(typeName)));
        assertThat(errors(result)).isEmpty();
        final var type = (Map<String, Object>) data(result).get("__type");
        assertThat(type).as("Type [%s] is not present in the schema.", typeName).isNotNull();
        return type;
    }

    private List<String> describedPropertyNames(final String typeName) {
        final var result = webApi.execute(input("{_entityType(eq: \"%s\"){properties{name}}}".formatted(typeName)));
        assertThat(errors(result)).isEmpty();
        final var types = (List<Map<String, Object>>) data(result).get("_entityType");
        assertThat(types).as("Type [%s] is not described by _entityType.", typeName).hasSize(1);
        return namesOf(types.getFirst().get("properties"));
    }

    private static List<String> namesOf(final Object objectsWithNames) {
        return ((List<Map<String, Object>>) objectsWithNames).stream().map(object -> (String) object.get("name")).toList();
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        if (useSavedDataPopulationScript()) {
            return;
        }

        final var john = save(new_(TgPersonName.class, "JOHN"));
        final var smith = save(new_composite(TgAuthor.class, john, "SMITH", null));
        save(new_composite(TgAuthorship.class, smith, "First Book"));
    }

}
