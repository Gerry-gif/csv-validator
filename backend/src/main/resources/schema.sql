CREATE TABLE IF NOT EXISTS validation_task (
    id INTEGER PRIMARY KEY,
    file_name TEXT NOT NULL,
    uploaded_at INTEGER NOT NULL,
    total_count INTEGER NOT NULL CHECK (total_count >= 0),
    valid_count INTEGER NOT NULL CHECK (valid_count >= 0),
    invalid_count INTEGER NOT NULL CHECK (invalid_count >= 0),
    CHECK (total_count = valid_count + invalid_count)
);

CREATE INDEX IF NOT EXISTS idx_validation_task_uploaded
    ON validation_task (uploaded_at DESC, id DESC);

CREATE TABLE IF NOT EXISTS validation_record (
    task_id INTEGER NOT NULL REFERENCES validation_task(id),
    record_no INTEGER NOT NULL CHECK (record_no > 0),
    name TEXT NOT NULL,
    email TEXT NOT NULL,
    department TEXT NOT NULL,
    errors TEXT NOT NULL CHECK (json_type(errors) = 'array'),
    PRIMARY KEY (task_id, record_no)
);
