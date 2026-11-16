-- Indexes survey answers by survey id and validated flag, so a query for the validated answers of a
-- survey reads only those rows instead of converting every survey_answer payload to jsonb.
-- PostgreSQL uses it only for WHERE clauses with these exact expressions:
--   fk_name = 'survey_answer'
--   AND (payload::jsonb ->> 'surveyId') = ...
--   AND (payload::jsonb ->> 'validated') = ...
--
-- Repeatable migration: re-applied whenever this file changes, so it must stay idempotent.
-- To change the definition, drop the index first (or rename it); to remove it, replace the contents
-- with a DROP INDEX IF EXISTS instead of deleting this file.
-- Not built CONCURRENTLY: it blocks writes to resource for well under a second on current data.
-- Skipped when public.resource doesn't exist yet: on an empty database the table is created after
-- Flyway runs (by Hibernate's schema generation), and the index is then not created.
DO $$
BEGIN
    IF to_regclass('public.resource') IS NOT NULL THEN
        CREATE INDEX IF NOT EXISTS resource_survey_answer_sid_validated
            ON public.resource ((payload::jsonb ->> 'surveyId'), (payload::jsonb ->> 'validated'))
            WHERE fk_name = 'survey_answer';
    END IF;
END
$$;
