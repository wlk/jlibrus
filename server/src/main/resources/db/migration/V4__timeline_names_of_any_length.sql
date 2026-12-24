-- Portable: runs unchanged on SQLite and PostgreSQL (SQLite cannot change a column's type, so the columns are replaced).
-- Librus names have no limit: the teachers notified of a justification are joined into one author.
ALTER TABLE timeline_entry ADD COLUMN subject_text TEXT;
ALTER TABLE timeline_entry ADD COLUMN author_text TEXT;
UPDATE timeline_entry SET subject_text = subject, author_text = author;
ALTER TABLE timeline_entry DROP COLUMN subject;
ALTER TABLE timeline_entry DROP COLUMN author;
ALTER TABLE timeline_entry RENAME COLUMN subject_text TO subject;
ALTER TABLE timeline_entry RENAME COLUMN author_text TO author;
