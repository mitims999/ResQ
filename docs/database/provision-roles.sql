-- One-time setup, run by the project owner (for example in the Supabase SQL editor).
-- Creates four login roles and two schemas. No passwords are stored here.
--
-- After running it, set a strong, different password for each role yourself:
--   ALTER ROLE resq_app PASSWORD '...';
-- Do not save those statements to a file or the repository, or paste them into chat.
--
-- Through the Session Pooler the JDBC user name is <role>.<project-ref>.
-- Do not add resq or resq_it to the Data API's exposed schemas.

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
