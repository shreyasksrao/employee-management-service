-- Where people work. A location decides an employee's holidays and, if set, their working week.
CREATE TABLE locations (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  country_code CHAR(2) NOT NULL,
  name VARCHAR(120) NOT NULL,
  -- Weekday names such as MONDAY. NULL follows APP_WORKING_DAYS.
  working_days TEXT[],
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT locations_country_check CHECK (country_code ~ '^[A-Z]{2}$'),
  CONSTRAINT locations_name_not_blank_check CHECK (btrim(name) <> ''),
  CONSTRAINT locations_working_days_check CHECK (
    working_days IS NULL
    OR (cardinality(working_days) > 0 AND working_days <@ ARRAY[
      'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']))
);
CREATE UNIQUE INDEX locations_country_name_unique ON locations (country_code, lower(name));

-- An employee's base location from a date until the next row's date. Days before the first row, and
-- employees without rows, follow the company's settings and the holidays for everyone.
CREATE TABLE employee_base_locations (
  employee_id UUID NOT NULL REFERENCES employees(id) ON DELETE CASCADE,
  effective_from DATE NOT NULL,
  location_id UUID NOT NULL REFERENCES locations(id) ON DELETE RESTRICT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (employee_id, effective_from)
);
CREATE INDEX employee_base_locations_location_idx ON employee_base_locations (location_id);

-- A holiday is for everyone (both columns NULL), one country, or one location. Existing ones stay
-- for everyone.
ALTER TABLE holidays
  ADD COLUMN country_code CHAR(2),
  ADD COLUMN location_id UUID REFERENCES locations(id) ON DELETE RESTRICT,
  ADD CONSTRAINT holidays_country_check CHECK (country_code ~ '^[A-Z]{2}$'),
  ADD CONSTRAINT holidays_one_region_check CHECK (country_code IS NULL OR location_id IS NULL),
  DROP CONSTRAINT holidays_date_unique,
  ADD CONSTRAINT holidays_date_region_unique
    UNIQUE NULLS NOT DISTINCT (holiday_date, country_code, location_id);
CREATE INDEX holidays_location_idx ON holidays (location_id);
