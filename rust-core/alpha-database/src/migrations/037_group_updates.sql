-- Changes to a group shown in its history ("Anna added Boris"): who did what to
-- whom, never a sentence; each phone words it in its own language and from the
-- reader's side when it shows the row.
CREATE TABLE IF NOT EXISTS group_updates (
    id TEXT PRIMARY KEY,
    chat_id TEXT NOT NULL REFERENCES chats(id) ON DELETE CASCADE,
    actor TEXT NOT NULL,            -- account key (hex) of who made the change
    action TEXT NOT NULL,
    target TEXT NOT NULL DEFAULT '',
    detail TEXT NOT NULL DEFAULT '{}',  -- JSON: name snapshots, new title, ...
    created_at TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_group_updates_chat ON group_updates(chat_id, created_at);
