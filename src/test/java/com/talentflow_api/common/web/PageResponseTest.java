package com.talentflow_api.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;

class PageResponseTest {

    @Test
    void copiesSpringPageMetadata() {
        @SuppressWarnings("unchecked")
        Page<String> page = mock(Page.class);
        when(page.getContent()).thenReturn(List.of("a"));
        when(page.getNumber()).thenReturn(2);
        when(page.getSize()).thenReturn(10);
        when(page.getTotalElements()).thenReturn(21L);
        when(page.getTotalPages()).thenReturn(3);

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.content()).containsExactly("a");
        assertThat(response.page()).isEqualTo(2);
        assertThat(response.size()).isEqualTo(10);
        assertThat(response.totalElements()).isEqualTo(21);
        assertThat(response.totalPages()).isEqualTo(3);
    }
}
