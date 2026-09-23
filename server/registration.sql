-- migration: 0
CREATE TABLE IF NOT EXISTS schema_migrations (
    version INTEGER PRIMARY KEY NOT NULL
);
INSERT OR IGNORE INTO schema_migrations (version) VALUES (0);

-- migration: 1
CREATE TABLE IF NOT EXISTS settings (
    port INTEGER NOT NULL,
    server_id TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS registration (
    uuid TEXT PRIMARY KEY,
    description TEXT NOT NULL
);

-- statement: migration_applied
SELECT 1 FROM schema_migrations WHERE version = ?;

-- statement: record_migration
INSERT INTO schema_migrations (version) VALUES (?);

-- statement: insert_registration
INSERT INTO registration (uuid, description) VALUES (?, ?);

-- statement: select_server_id
SELECT server_id FROM settings LIMIT 1;

-- statement: update_settings_port
UPDATE settings SET port = ?;

-- statement: insert_settings
INSERT INTO settings (port, server_id) VALUES (?, ?);
