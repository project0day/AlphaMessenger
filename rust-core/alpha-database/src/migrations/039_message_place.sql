-- Where a message stands in its chat, apart from the time it shows: `created_at` is
-- the sender's clock, and one running late would put a new message above older ones.
ALTER TABLE messages ADD COLUMN sort_at TEXT NOT NULL DEFAULT '';
UPDATE messages SET sort_at = created_at;
CREATE INDEX IF NOT EXISTS idx_messages_chat_place ON messages(chat_id, sort_at, id);
-- A row written without a place stands at its time.
CREATE TRIGGER IF NOT EXISTS messages_place_ai AFTER INSERT ON messages WHEN new.sort_at = ''
BEGIN
    UPDATE messages SET sort_at = created_at WHERE rowid = new.rowid;
END;
