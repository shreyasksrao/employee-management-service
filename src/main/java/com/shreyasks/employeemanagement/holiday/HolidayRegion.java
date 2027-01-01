package com.shreyasks.employeemanagement.holiday;

import java.util.UUID;

/** Whom a holiday is for: one country, one location, or everyone when both are null. */
record HolidayRegion(String countryCode, UUID locationId) {}
