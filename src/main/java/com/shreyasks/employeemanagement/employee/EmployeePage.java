package com.shreyasks.employeemanagement.employee;

import com.shreyasks.employeemanagement.http.PageResponse;
import java.util.List;

public record EmployeePage(List<Employee> employees, PageResponse.Pagination pagination) {}
