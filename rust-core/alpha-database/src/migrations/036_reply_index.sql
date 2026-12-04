-- Reactions, edits and deletes are found by the message they point at.
CREATE INDEX IF NOT EXISTS idx_messages_reply ON messages(reply_to, msg_type) WHERE reply_to IS NOT NULL;
