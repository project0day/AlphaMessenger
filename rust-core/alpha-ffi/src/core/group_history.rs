//! Group history rows as each reader sees them.
//!
//! A row is stored as who did what to whom (account keys), never as a sentence.
//! It is shaped here for this phone: our own key becomes "self" so the app can
//! say "You" / "you", and every name is the one this phone knows now, falling
//! back to the name the actor's phone sent with the change.

use super::*;
use alpha_database::models::{Message, MessageType as DbMessageType};
use std::collections::HashMap;

impl AlphaMessengerCore {
    /// Rewrites the content of every group update in [messages] to
    /// `{"a", "by", "to", "byName", "toName", "d"}`.
    pub(super) fn shape_group_updates(&self, chat_id: &str, messages: &mut [Message]) {
        if !messages.iter().any(|m| m.msg_type == DbMessageType::GroupUpdate) { return; }
        let own = self.own_hex_in(chat_id);
        let conn = self.db.connection();
        let names = known_names(&conn);
        for m in messages.iter_mut().filter(|m| m.msg_type == DbMessageType::GroupUpdate) {
            let raw: serde_json::Value = m.content.as_deref()
                .and_then(|c| serde_json::from_str(c).ok()).unwrap_or_default();
            let action = raw.get("a").and_then(|v| v.as_str()).unwrap_or_default();
            let target = raw.get("t").and_then(|v| v.as_str()).unwrap_or_default();
            let mut detail = raw.get("d").cloned().filter(|d| d.is_object()).unwrap_or_else(|| serde_json::json!({}));
            let sent_actor = take_str(&mut detail, "an");
            let sent_target = take_str(&mut detail, "tn");
            let side = |pk: &str, sent: String| -> (String, String) {
                if pk.is_empty() { return (String::new(), String::new()); }
                if pk == own { return ("self".into(), String::new()); }
                (pk.to_string(), names.get(pk).cloned().unwrap_or(sent))
            };
            let (by, by_name) = side(&m.sender_id, sent_actor);
            let (to, to_name) = side(target, sent_target);
            m.content = Some(serde_json::json!({
                "a": action, "by": by, "to": to, "byName": by_name, "toName": to_name, "d": detail,
            }).to_string());
        }
    }

    /// The admins' log as this phone reads it: our key as "self", known names.
    pub(super) fn shape_audit_log(&self, chat_id: &str, raw: &str) -> String {
        let Ok(serde_json::Value::Array(mut entries)) = serde_json::from_str::<serde_json::Value>(raw) else {
            return raw.to_string();
        };
        let own = self.own_hex_in(chat_id);
        let names = known_names(&self.db.connection());
        for e in entries.iter_mut() {
            for (key, name_key) in [("actor", "actor_name"), ("target", "target_name")] {
                let pk = e.get(key).and_then(|v| v.as_str()).unwrap_or_default().to_string();
                if pk.is_empty() { continue; }
                if pk == own {
                    e[key] = serde_json::json!("self");
                } else if let Some(n) = names.get(&pk) {
                    e[name_key] = serde_json::json!(n);
                }
            }
        }
        serde_json::Value::Array(entries).to_string()
    }

    /// The first row of a group we made (ours only: members joining later see
    /// who added them instead).
    pub(super) fn note_created(&self, chat_id: &str, title: &str) {
        let own = self.own_hex_in(chat_id);
        if own.is_empty() { return; }
        let conn = self.db.connection();
        alpha_database::group_roles::record_update(
            &conn, chat_id, &format!("created:{chat_id}"), &own, "created", "",
            &serde_json::json!({ "title": title }).to_string(), &chrono::Utc::now().to_rfc3339(),
        );
    }

    /// The name this phone knows for an account in a chat ("" for us or unknown).
    pub(super) fn account_name(&self, chat_id: &str, pk_hex: &str) -> String {
        if pk_hex.is_empty() || pk_hex == self.own_hex_in(chat_id) { return String::new(); }
        let conn = self.db.connection();
        known_names(&conn).remove(pk_hex).unwrap_or_default()
    }
}

fn take_str(v: &mut serde_json::Value, key: &str) -> String {
    v.as_object_mut().and_then(|o| o.remove(key))
        .and_then(|s| s.as_str().map(str::to_string)).unwrap_or_default()
}

/// Account key -> the name its profile carries, over every phone of the account.
fn known_names(conn: &rusqlite::Connection) -> HashMap<String, String> {
    known_people(conn).into_iter().map(|(pk, (name, _))| (pk, name)).collect()
}

/// Account key -> (name, avatar path) of everyone a group of ours showed us.
pub(super) fn known_people(conn: &rusqlite::Connection) -> HashMap<String, (String, String)> {
    let mut out = HashMap::new();
    for (k, pk) in KeyValueRepo::list_prefix(conn, "member_npub:").unwrap_or_default() {
        if pk.is_empty() || out.contains_key(&pk) { continue; }
        let Some(sig) = k.strip_prefix("member_npub:") else { continue };
        let Some(c) = alpha_database::ContactRepo::get(conn, sig).ok().flatten() else { continue };
        let Some(name) = c.display_name.filter(|n| !n.is_empty() && !n.starts_with("peer…")) else { continue };
        out.insert(pk, (name, c.avatar_path));
    }
    out
}
