package com.shreyasks.employeemanagement.http;

import java.util.List;

/**
 * Who is making a request, as established by a {@link CallerAuthenticator}.
 *
 * @param subject the identity an employee record can be linked to
 * @param roles the service's own role names: {@code manager}, {@code platform_admin}
 */
record Caller(String subject, List<String> roles) {}
