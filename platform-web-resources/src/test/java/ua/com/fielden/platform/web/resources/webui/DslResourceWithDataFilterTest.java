package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Injector;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.MediaType;
import org.restlet.data.Method;
import org.restlet.data.Status;
import org.restlet.representation.StringRepresentation;
import org.restlet.routing.Router;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.sample.domain.TgEntityWithDslText;
import ua.com.fielden.platform.serialisation.api.ISerialiser;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.factories.webui.DslResourceFactory;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.test.WebResourcesTestDataFilter;
import ua.com.fielden.platform.web.resources.test.WebResourcesWithDataFilterTestRunner;

import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.AbstractEntity.VERSION;
import static ua.com.fielden.platform.serialisation.api.SerialiserEngines.JACKSON;
import static ua.com.fielden.platform.web.resources.test.WebResourcesTestDataFilter.HIDDEN_KEY;
import static ua.com.fielden.platform.web.resources.webui.DslResource.ANALYSIS;
import static ua.com.fielden.platform.web.resources.webui.DslResource.TEXT;
import static ua.com.fielden.platform.web.resources.webui.test_entities.DslSupportForTest.CALLS;

/// Tests that [DslResource] retrieves persisted entities with the data filter of the current user, which is [WebResourcesTestDataFilter].
///
@RunWith(WebResourcesWithDataFilterTestRunner.class)
public class DslResourceWithDataFilterTest extends AbstractWebResourceWithDaoTestCase {

    @Test
    public void language_support_is_available_only_for_entities_that_are_visible_to_the_user() {
        final var visible = save(new_(TgEntityWithDslText.class, "VISIBLE"));
        final var hidden = save(new_(TgEntityWithDslText.class, HIDDEN_KEY));
        final int calls = CALLS.get();

        assertEquals(Status.SUCCESS_OK, analyse(visible));
        assertEquals(calls + 1, CALLS.get());

        assertEquals(Status.CLIENT_ERROR_NOT_FOUND, analyse(hidden));
        assertEquals("The language support should not be called.", calls + 1, CALLS.get());
    }

    private Status analyse(final TgEntityWithDslText entity) {
        final var holder = new CentreContextHolder()
                .setModifHolder(Map.of(ID, entity.getId(), VERSION, entity.getVersion()))
                .setCustomObject(Map.of(TEXT, "text"));
        final var body = new String(getInstance(ISerialiser.class).serialise(holder, JACKSON), UTF_8);
        final var request = new Request(Method.POST, "https://tgdev.com/dsl/%s/expression/%s".formatted(TgEntityWithDslText.class.getName(), ANALYSIS),
                                        new StringRepresentation(body, MediaType.APPLICATION_JSON));
        request.getResourceRef().setBaseRef("https://tgdev.com"); // routes are matched relative to it
        final var response = new Response(request);
        final var router = new Router(new Context());
        router.attach(DslResourceFactory.BINDING_PATH, new DslResourceFactory(getInstance(IWebUiConfig.class), getInstance(Injector.class)));
        router.handle(request, response);
        return response.getStatus();
    }

    @Override
    public boolean saveDataPopulationScriptToFile() {
        return false;
    }

    @Override
    public boolean useSavedDataPopulationScript() {
        return false;
    }

}
