package main

import (
	"database/sql"
	"path/filepath"
	"testing"

	_ "modernc.org/sqlite"
)

func openTestDatabase(t *testing.T) *sql.DB {
	t.Helper()
	database, err := sql.Open("sqlite", filepath.Join(t.TempDir(), "test.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { database.Close() })
	return database
}

func TestApplyMigrationsCreatesSchemaAndRecordsVersions(t *testing.T) {
	database := openTestDatabase(t)

	if err := applyMigrations(database); err != nil {
		t.Fatalf("applyMigrations() error = %v", err)
	}

	var count int
	if err := database.QueryRow("SELECT COUNT(*) FROM schema_migrations").Scan(&count); err != nil {
		t.Fatal(err)
	}
	if count != 2 {
		t.Fatalf("migration count = %d, want 2", count)
	}

	for _, table := range []string{"settings", "registration"} {
		var tableCount int
		err := database.QueryRow(
			"SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?",
			table,
		).Scan(&tableCount)
		if err != nil {
			t.Fatal(err)
		}
		if tableCount != 1 {
			t.Fatalf("table %q was not created", table)
		}
	}
}

func TestApplyMigrationsIsIdempotent(t *testing.T) {
	database := openTestDatabase(t)

	if err := applyMigrations(database); err != nil {
		t.Fatal(err)
	}
	if err := applyMigrations(database); err != nil {
		t.Fatalf("second applyMigrations() error = %v", err)
	}

	var count int
	if err := database.QueryRow("SELECT COUNT(*) FROM schema_migrations").Scan(&count); err != nil {
		t.Fatal(err)
	}
	if count != 2 {
		t.Fatalf("migration count after rerun = %d, want 2", count)
	}
}

func TestApplyMigrationSetAppliesFutureMigration(t *testing.T) {
	database := openTestDatabase(t)
	if err := applyMigrations(database); err != nil {
		t.Fatal(err)
	}

	futureMigration := map[int]string{
		2: "CREATE TABLE future_data (value TEXT NOT NULL);",
	}
	if err := applyMigrationSet(database, futureMigration); err != nil {
		t.Fatalf("apply future migration error = %v", err)
	}
	if err := applyMigrationSet(database, futureMigration); err != nil {
		t.Fatalf("reapply future migration error = %v", err)
	}

	var tableCount, migrationCount int
	if err := database.QueryRow(
		"SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'future_data'",
	).Scan(&tableCount); err != nil {
		t.Fatal(err)
	}
	if err := database.QueryRow(
		"SELECT COUNT(*) FROM schema_migrations WHERE version = 2",
	).Scan(&migrationCount); err != nil {
		t.Fatal(err)
	}
	if tableCount != 1 || migrationCount != 1 {
		t.Fatalf("future table count = %d, migration count = %d; want 1, 1", tableCount, migrationCount)
	}
}
