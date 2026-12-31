package ua.com.fielden.platform.web.centre;

import org.junit.Test;
import org.junit.runner.RunWith;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.sample.domain.TgCentreDiffSerialisationPersistentChild;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.test.WebResourcesTestDataFilter;
import ua.com.fielden.platform.web.resources.test.WebResourcesWithDataFilterTestRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.fetchKeyAndDescOnly;
import static ua.com.fielden.platform.web.centre.CentreUpdater.ID_PREFIX;
import static ua.com.fielden.platform.web.centre.CentreUpdater.restorePreviouslyRunCentre;
import static ua.com.fielden.platform.web.centre.CentreUpdaterTestMixin.ROOT;
import static ua.com.fielden.platform.web.centre.CentreUpdaterTestMixin.create;
import static ua.com.fielden.platform.web.resources.test.WebResourcesTestDataFilter.HIDDEN_KEY;

/// Tests that a PREVIOUSLY_RUN centre is restored from a diff string with the data filter of the current user.
/// The client keeps the diff string, so it may name any entity as the value of a crit-only single criterion, by id or by key.
///
/// The data filter is [WebResourcesTestDataFilter], which hides [TgCentreDiffSerialisationPersistentChild] with key `FILTERED`.
/// The centre is the one of [CentreUpdaterTestMixin], whose crit-only single criterion `entityPropCritSingle` is of that type.
///
@RunWith(WebResourcesWithDataFilterTestRunner.class)
public class PreviouslyRunCentreRestorationWithDataFilterTest extends AbstractWebResourceWithDaoTestCase {

    private static final String CRITERION = "entityPropCritSingle";
    private static final String VISIBLE_KEY = "VISIBLE";

    @Override
    protected void populateDomain() {
        super.populateDomain();
        save(new_(TgCentreDiffSerialisationPersistentChild.class, VISIBLE_KEY));
        save(new_(TgCentreDiffSerialisationPersistentChild.class, HIDDEN_KEY));
    }

    @Test
    public void entity_visible_through_the_data_filter_is_restored_by_id() {
        final var entity = findIgnoringDataFilter(VISIBLE_KEY);

        assertEquals(entity, criterionValueRestoredFrom(ID_PREFIX + entity.getId()));
    }

    @Test
    public void entity_visible_through_the_data_filter_is_restored_by_key() {
        assertEquals(findIgnoringDataFilter(VISIBLE_KEY), criterionValueRestoredFrom(VISIBLE_KEY));
    }

    @Test
    public void entity_hidden_by_the_data_filter_is_not_restored_by_id() {
        final var entity = findIgnoringDataFilter(HIDDEN_KEY);

        assertNull(criterionValueRestoredFrom(ID_PREFIX + entity.getId()));
    }

    @Test
    public void entity_hidden_by_the_data_filter_is_not_restored_by_key() {
        assertNull(criterionValueRestoredFrom(HIDDEN_KEY));
    }

    /// Restores the centre from a diff string whose only change is `serialisedValue` of [#CRITERION], as a client may send it.
    /// Returns the value of the criterion in the restored centre.
    ///
    private Object criterionValueRestoredFrom(final String serialisedValue) {
        final var previouslyRunDiffString = "{\"PROPERTIES\":{\"%s\":{\"VALUE\":\"%s\"}}}".formatted(CRITERION, serialisedValue);
        final var centre = restorePreviouslyRunCentre(previouslyRunDiffString, create(), ROOT, getInstance(ICompanionObjectFinder.class));
        return centre.getFirstTick().getValue(ROOT, CRITERION);
    }

    private TgCentreDiffSerialisationPersistentChild findIgnoringDataFilter(final String key) {
        return co(TgCentreDiffSerialisationPersistentChild.class)
            .findByKeyAndFetch(false, fetchKeyAndDescOnly(TgCentreDiffSerialisationPersistentChild.class), key);
    }

}
