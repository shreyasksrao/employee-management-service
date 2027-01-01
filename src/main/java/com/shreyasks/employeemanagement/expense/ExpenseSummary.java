package com.shreyasks.employeemanagement.expense;

import java.math.BigDecimal;
import java.util.List;

public record ExpenseSummary(
    long entryCount,
    BigDecimal totalAmount,
    long employeeCount,
    long tagCount,
    String currency,
    List<ExpenseTagSummary> byTag,
    List<ExpenseDaySummary> byDay) {

  public record ExpenseTagSummary(String tag, long entryCount, BigDecimal amount) {}

  public record ExpenseDaySummary(String date, long entryCount, BigDecimal amount) {}
}
