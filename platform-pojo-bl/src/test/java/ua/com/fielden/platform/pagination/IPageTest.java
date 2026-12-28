package ua.com.fielden.platform.pagination;

import org.junit.Test;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.pagination.IPage.ERR_NON_POSITIVE_PAGE_CAPACITY;
import static ua.com.fielden.platform.pagination.IPage.realPageCount;

public class IPageTest {

    @Test
    public void realPageCount_is_the_least_number_of_pages_that_hold_all_instances() {
        assertThat(realPageCount(0, 5)).isEqualTo(0);
        assertThat(realPageCount(1, 5)).isEqualTo(1);
        assertThat(realPageCount(10, 5)).isEqualTo(2);
        assertThat(realPageCount(11, 5)).isEqualTo(3);
    }

    @Test
    public void realPageCount_rejects_a_page_capacity_that_is_not_positive() {
        for (final var pageCapacity : List.of(0, -5)) {
            assertThatThrownBy(() -> realPageCount(10, pageCapacity))
                    .isInstanceOf(InvalidArgumentException.class)
                    .hasMessage(ERR_NON_POSITIVE_PAGE_CAPACITY.formatted(pageCapacity));
        }
    }

}
