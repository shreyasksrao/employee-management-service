package com.shreyasks.employeemanagement.location;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.util.Locale;
import java.util.Set;

/** ISO 3166-1 alpha-2 codes, such as IN. */
public final class CountryCodes {

  private static final Set<String> CODES = Set.of(Locale.getISOCountries());

  private CountryCodes() {}

  public static String normalize(String value) {
    String code = value.trim().toUpperCase(Locale.ROOT);
    if (CODES.contains(code)) return code;
    throw DomainErrors.validation("countryCode must be a two-letter ISO country code, such as IN.");
  }
}
