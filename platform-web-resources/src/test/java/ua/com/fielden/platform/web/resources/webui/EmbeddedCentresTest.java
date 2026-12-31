package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import com.google.inject.Injector;
import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.ui.menu.sample.MiUserRole;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.view.master.EntityMaster;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

/// A test case for [IWebUiConfig#getEmbeddedCentres()].
///
public class EmbeddedCentresTest extends AbstractWebResourceWithDaoTestCase {

    @Inject private Injector injector;
    @Inject private IWebUiConfig webUiConfig;

    @Test
    public void a_thread_receives_all_embedded_centres_while_another_one_is_still_calculating_them() {
        final var config = new EmptyWebUiConfig(injector);
        final var receivedByAnotherThread = new AtomicReference<Set<?>>();
        config.configApp().addMaster(new EntityMaster<>(TgVehicleModel.class, null, injector) {
            @Override
            public Optional<EntityCentre<?>> getEmbeddedCentre() {
                // The calculation that gets here first waits until another thread has received embedded centres.
                if (receivedByAnotherThread.compareAndSet(null, Set.of())) {
                    receivedByAnotherThread.set(CompletableFuture.supplyAsync(() -> Set.copyOf(config.getEmbeddedCentres().keySet())).orTimeout(30, SECONDS).join());
                }
                return Optional.of(webUiConfig.getCentres().get(MiUserRole.class));
            }
        });

        assertThat(config.getEmbeddedCentres()).containsOnlyKeys(MiUserRole.class);
        assertThat(receivedByAnotherThread.get()).isEqualTo(Set.of(MiUserRole.class));
    }

}
