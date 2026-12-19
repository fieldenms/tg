package ua.com.fielden.platform.eql.retrieval;

import org.junit.Test;
import ua.com.fielden.platform.entity.query.EntityAggregates;
import ua.com.fielden.platform.entity.query.model.AggregatedResultQueryModel;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.eql.retrieval.exceptions.EntityRetrievalException;
import ua.com.fielden.platform.eql.retrieval.exceptions.QueryTimeBudgetExceededException;
import ua.com.fielden.platform.sample.domain.TgPersonName;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.time.Duration;
import java.util.stream.IntStream;

import static java.time.Duration.ZERO;
import static java.time.Duration.ofHours;
import static java.time.Duration.ofMillis;
import static java.time.Duration.ofSeconds;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.dao.QueryExecutionModel.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.eql.retrieval.QueryTimeBudget.ERR_TIME_BUDGET_EXCEEDED;
import static ua.com.fielden.platform.eql.retrieval.QueryTimeBudget.callWithin;

public class QueryTimeBudgetTest extends AbstractDaoTestCase {

    private static final int NUMBER_OF_PERSONS = 60;
    private static final EntityResultQueryModel<TgPersonName> ALL_PERSONS = select(TgPersonName.class).model();

    @Test
    public void query_that_exceeds_the_budget_is_cancelled() {
        final long start = System.nanoTime();

        assertThatThrownBy(() -> callWithin(ofSeconds(1), this::executeSlowQuery))
                .isInstanceOf(QueryTimeBudgetExceededException.class)
                .hasMessage(ERR_TIME_BUDGET_EXCEEDED);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isBetween(ofMillis(900), ofSeconds(10));
    }

    @Test
    public void queries_outside_of_a_block_with_a_budget_are_not_affected_by_its_outcome() {
        assertThatThrownBy(() -> callWithin(ZERO, this::countPersons)).isInstanceOf(QueryTimeBudgetExceededException.class);

        assertThat(countPersons()).isEqualTo(NUMBER_OF_PERSONS);
    }

    @Test
    public void queries_within_the_budget_return_their_results() {
        assertThat(callWithin(ofSeconds(30), this::countPersons)).isEqualTo(NUMBER_OF_PERSONS);
        assertThat(callWithin(ofSeconds(30), () -> co(TgPersonName.class).getAllEntities(from(ALL_PERSONS).model()))).hasSize(NUMBER_OF_PERSONS);
        assertThat(callWithin(ofSeconds(30), this::streamPersons)).isEqualTo(NUMBER_OF_PERSONS);
    }

    @Test
    public void query_is_not_executed_if_there_is_no_time_left() {
        assertThatThrownBy(() -> callWithin(ZERO, this::countPersons))
                .isInstanceOf(QueryTimeBudgetExceededException.class)
                .hasMessage(ERR_TIME_BUDGET_EXCEEDED)
                .hasNoCause();
        assertThatThrownBy(() -> callWithin(ZERO, this::streamPersons))
                .hasRootCauseInstanceOf(QueryTimeBudgetExceededException.class);
    }

    @Test
    public void all_queries_of_a_block_share_its_budget() {
        assertThatThrownBy(() -> callWithin(ofMillis(300), () -> {
            assertThat(countPersons()).isEqualTo(NUMBER_OF_PERSONS);
            sleep(ofMillis(350));
            return countPersons();
        })).isInstanceOf(QueryTimeBudgetExceededException.class);
    }

    @Test
    public void earlier_deadline_applies_to_nested_blocks() {
        assertThatThrownBy(() -> callWithin(ZERO, () -> callWithin(ofHours(1), this::countPersons)))
                .isInstanceOf(QueryTimeBudgetExceededException.class);

        final int count = callWithin(ofHours(1), () -> {
            assertThatThrownBy(() -> callWithin(ZERO, this::countPersons)).isInstanceOf(QueryTimeBudgetExceededException.class);
            return countPersons();
        });
        assertThat(count).isEqualTo(NUMBER_OF_PERSONS);
    }

    @Test
    public void failure_for_another_reason_is_not_reported_as_exceeding_the_budget() {
        final AggregatedResultQueryModel divisionByZero = select(TgPersonName.class).yield().beginExpr().val(1).div().beginExpr().countAll().sub().countAll().endExpr().endExpr().as("result").modelAsAggregate();

        assertThatThrownBy(() -> callWithin(ofSeconds(30), () -> co(EntityAggregates.class).getAllEntities(from(divisionByZero).model())))
                .isInstanceOf(EntityRetrievalException.class)
                .isNotInstanceOf(QueryTimeBudgetExceededException.class);
    }

    private int countPersons() {
        return co(TgPersonName.class).count(ALL_PERSONS);
    }

    private long streamPersons() {
        try (final var stream = co(TgPersonName.class).stream(from(ALL_PERSONS).model())) {
            return stream.count();
        }
    }

    /// Counts the rows of a join without conditions, of which there are `NUMBER_OF_PERSONS` to the power of 7.
    ///
    private int executeSlowQuery() {
        return co(TgPersonName.class).count(
                select(TgPersonName.class).as("p1")
                        .join(TgPersonName.class).as("p2").on().prop("p2.id").isNotNull()
                        .join(TgPersonName.class).as("p3").on().prop("p3.id").isNotNull()
                        .join(TgPersonName.class).as("p4").on().prop("p4.id").isNotNull()
                        .join(TgPersonName.class).as("p5").on().prop("p5.id").isNotNull()
                        .join(TgPersonName.class).as("p6").on().prop("p6.id").isNotNull()
                        .join(TgPersonName.class).as("p7").on().prop("p7.id").isNotNull()
                        .model());
    }

    private static void sleep(final Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (final InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();
        IntStream.range(0, NUMBER_OF_PERSONS).forEach(i -> save(new_(TgPersonName.class, "PERSON %s".formatted(i))));
    }

}
