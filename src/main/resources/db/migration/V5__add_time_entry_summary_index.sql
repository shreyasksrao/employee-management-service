CREATE INDEX IF NOT EXISTS time_entries_start_idx ON time_entries (start_time DESC, id DESC);
