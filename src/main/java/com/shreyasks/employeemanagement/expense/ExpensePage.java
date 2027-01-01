package com.shreyasks.employeemanagement.expense;

import com.shreyasks.employeemanagement.http.PageResponse;
import java.util.List;

public record ExpensePage(List<Expense> expenses, PageResponse.Pagination pagination) {}
