package com.talentflow_api.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PageRequestsTest {

    @Test
    void capsPageSizeAndKeepsSort() {
        Pageable pageable = PageRequests.of(2, 10_000, Sort.by("createdAt").descending());

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(PageRequests.MAX_SIZE);
        assertThat(pageable.getSort().getOrderFor("createdAt").isDescending()).isTrue();
    }

    @Test
    void defaultsNullArguments() {
        Pageable pageable = PageRequests.of(null, null, null);

        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(PageRequests.DEFAULT_SIZE);
        assertThat(pageable.getSort().isUnsorted()).isTrue();
    }
}
