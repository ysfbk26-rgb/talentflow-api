package com.talentflow_api.common.web;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class PageRequests {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 200;

    private PageRequests() {}

    public static Pageable of(Integer page, Integer size, Sort sort) {
        int resolvedPage = page == null ? 0 : Math.max(page, 0);
        int requestedSize = size == null ? DEFAULT_SIZE : size;
        int resolvedSize = Math.min(Math.max(requestedSize, 1), MAX_SIZE);
        Sort resolvedSort = sort == null ? Sort.unsorted() : sort;
        return PageRequest.of(resolvedPage, resolvedSize, resolvedSort);
    }
}
