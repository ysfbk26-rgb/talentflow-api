-- How each assistant answer was produced (engine, model, facts given, facts cited, checks), for the "How I know" panel.
ALTER TABLE ai_interactions
    ADD COLUMN grounding jsonb;
