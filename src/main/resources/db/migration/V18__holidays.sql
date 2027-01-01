-- Days off for everyone. They decide daily attendance statuses and whether leave covers a day.
CREATE TABLE holidays (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  holiday_date DATE NOT NULL,
  name VARCHAR(120) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT holidays_date_unique UNIQUE (holiday_date),
  CONSTRAINT holidays_name_not_blank_check CHECK (btrim(name) <> '')
);
