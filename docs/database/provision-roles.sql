-- One-time setup, run by the Neon project owner in the Neon SQL Editor.
-- Creates four login roles and two schemas. No passwords are stored here.
--
-- Create these roles with this SQL, never with the Console, CLI or API: roles made there are
-- members of neon_superuser and can read and write all data.
--
-- A role cannot log in until it has a password (minimum 60 bits of entropy). The SQL Editor keeps
-- statement history, so set a temporary password for each role and then use the Console's
-- "Reset password" to replace it:
--   ALTER ROLE resq_app WITH PASSWORD '...';
-- Do not save passwords to a file or the repository, or paste them into chat.
--
-- The JDBC user name is the role name. Leave Neon's Data API off.

BEGIN;

CREATE ROLE resq_migrator LOGIN;
CREATE ROLE resq_app LOGIN;
CREATE ROLE resq_it_migrator LOGIN;
CREATE ROLE resq_it_app LOGIN;

-- Needed so the current user may create a schema owned by another role.
GRANT resq_migrator, resq_it_migrator TO CURRENT_USER;

CREATE SCHEMA resq AUTHORIZATION resq_migrator;
CREATE SCHEMA resq_it AUTHORIZATION resq_it_migrator;

-- Table and sequence rights are granted by the Flyway migration.
GRANT USAGE ON SCHEMA resq TO resq_app;
GRANT USAGE ON SCHEMA resq_it TO resq_it_app;

COMMIT;
