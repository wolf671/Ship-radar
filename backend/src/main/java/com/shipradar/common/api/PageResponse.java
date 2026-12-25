package com.shipradar.common.api;

import java.util.List;

/** @param total matches on all pages */
public record PageResponse<T>(List<T> items, long total, int limit, int offset) {
}
