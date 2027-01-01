package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.http.PageResponse;
import java.util.List;

public record TimeEntryPage(List<TimeEntry> timeEntries, PageResponse.Pagination pagination) {}
