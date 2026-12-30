# Changelog

**English** | [한국어](CHANGELOG.ko.md)

All notable changes to DataLinq are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and the project aims to adhere to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.2.0] - 2026-12-30

### Changed

- **Run all follows the folder order.** It used to start every folder at once. Now only folders with
  the same number run at the same time (up to `max-parallel`), a destructive operation always runs
  alone, and in execute mode the run stops after a step with a failure.
- `datalinq run <index> --execute` asks before a `destructive=true` operation. Without a terminal it
  refuses with exit code 1. **Scripts that run destructive operations need the new `--yes` flag.**

### Fixed

- Run all (`a`) executed `destructive=true` operations without the confirmation a single run needs.
  It now asks once and lists all of them.
- The confirmation dialog cut off long `confirm=` texts.
- Operations that share a `handler=` could mix up their connections and dry-run flag when run at the
  same time. Every run now gets its own handler instance.
- `MigrationHandler.insert()` on PostgreSQL returned the first column instead of the generated key
  when the key was not the first column. Inserting into a table without a generated key could fail.
  It now returns -1 when there is no numeric key, also for drivers that report NULL or a ROWID.
- A migration that failed with a Java `Error`, such as a missing class, broke run all itself. It now
  counts as a failure of that migration.
- `options.batch-size` was ignored; ETL and `insertBatch()` now use it.
- A folder number too large for an int, such as a timestamp, crashed every command.
- `lookup()` and `queryFrom()` opened a new connection on every call. They now reuse one connection
  per datasource until the operation ends.
- The ETL error for a missing table named the wrong key (`target=` instead of `table=`).
- The README quick start put a comment behind `table=customers`, which became part of the table name.

## [0.1.0] - 2026-06-14

First functional cut: a cross-vendor JDBC data-migration tool with a TamboUI front-end.

### Added

- **Migration engine** - folder-scanning operation discovery (`sql/NN_Name/`), three
  operation types (ETL row copy, SCRIPT on the target, custom HANDLER), each run in a single
  target transaction (commit on success, rollback on error), **dry-run by default**.
- **Handlers** via `MigrationHandler` + ServiceLoader (no string reflection, GraalVM-friendly),
  with helpers for master/detail splits and generated-key FKs, plus coercing typed `Row`
  accessors (`getLong/getInt/getBigDecimal/getBool`).
- **Parallel batch runner** on virtual threads, bounded by `max-parallel`.
- **`application.yml` config** - named multi-datasource pool (any datasource can be a source or
  target), `defaults.source/target`, per-operation `source=`/`target=` overrides, and options
  (`batch-size`, `dry-run-default`, `language`, `max-parallel`, `mask-password`, `sql-dir`).
- **Structured connections** - datasources configured by `type` + `host`/`port`/`database`
  (sqlserver / mariadb / postgresql), with a `custom` type that keeps a hand-written URL.
- **JDBC drivers** - SQL Server, MariaDB/MySQL and PostgreSQL bundled; others downloadable from
  Maven Central via `datalinq driver <name>` (oracle / mysql / h2 / sqlite) into
  `~/.datalinq/drivers/`. Externally-loaded drivers are registered through a `DriverShim` so the
  JDK `DriverManager` will use them.
- **TamboUI TUI** (MVC; the controller is TUI/DB-free and unit-tested) with a Migrations menu
  (number shortcuts, mouse, run/dry-run/run-all), a **DB Connection** screen (two-pane datasource
  list / structured edit fields, test + save, default source/target, derived-URL preview), a
  **Settings** screen (options + a folder picker for the sql dir, with live menu refresh), and
  About / destructive-confirm dialogs. CJK-aware column alignment throughout.
- **CLI** - `tui` (default), `init`, `list`, `config`, `run <index> [--execute]`, `driver`,
  `i18n`, `logo`.
- **Distribution** - single droppable Shadow fat-jar (`datalinq.jar`) with default resources
  baked in, a jbang alias, and `datalinq init` to materialise editable defaults.
- **i18n** (English / Korean) from external `messages_<lang>.properties` overlaying the bundled
  defaults, and an external brand logo.

### Fixed

- Driver re-download failed on Windows with a cryptic file-lock error: external drivers are now
  loaded only for the commands that open connections (`tui`/`run`), so `driver <name>` can refresh
  an already-downloaded jar. Downloads also report HTTP status clearly and stage to a `.part` file
  before an atomic move (no truncated jars).
- Crash (`NoClassDefFoundError`) when pressing Esc on the main screen.
- DB Connection screen: column misalignment with CJK labels, and editable fields that could not be
  reached / edited (now a two-pane Left/Right navigation model).

### Notes

- `application.yml` holds credentials and is gitignored; copy `application.example.yml`.
- Targets Java 21 bytecode (Gradle toolchain), runs on any JDK 21+.
