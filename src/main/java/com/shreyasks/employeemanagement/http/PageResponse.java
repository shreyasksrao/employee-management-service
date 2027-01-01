package com.shreyasks.employeemanagement.http;

import java.util.List;

public record PageResponse<T>(List<T> items, Pagination pagination) {

  public record Pagination(long total, int limit, int offset) {}
}
