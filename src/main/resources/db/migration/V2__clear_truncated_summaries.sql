-- Summaries written by the keyword-only reviewer were the first 200 characters of the trick,
-- cut mid-word. Clear them so pages show a cleanly shortened preview instead.
UPDATE posts SET summary = NULL WHERE summary = LEFT(the_trick, 200);
