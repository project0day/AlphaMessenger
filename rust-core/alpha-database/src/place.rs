//! A message's place in its chat (`messages.sort_at`).
//!
//! The time a message shows comes from its sender's clock. Ordering by it puts a new
//! message above ones already on screen whenever two clocks disagree. So a message
//! that is arriving now takes the end of the chat, as it would from a server, while
//! one from the past (catching up after being offline) goes where its time says.
//! Either way one sender's messages keep the order they were sent in, whichever relay
//! was faster.

use chrono::{DateTime, Duration, SecondsFormat, Utc};
use rusqlite::{params, Connection};

use crate::error::Result;

/// Sent this recently, a message counts as arriving now; also how far apart two
/// phones' clocks may be without showing in the order.
const LIVE_SECS: i64 = 120;

fn parse(at: &str) -> Option<DateTime<Utc>> {
    DateTime::parse_from_rfc3339(at).ok().map(|t| t.with_timezone(&Utc))
}

fn text(at: DateTime<Utc>) -> String {
    at.to_rfc3339_opts(SecondsFormat::Nanos, false)
}

/// The place of a message about to be stored, sent at `created_at` by `sender_id`.
pub fn place_of(conn: &Connection, chat_id: &str, sender_id: &str, created_at: &str, now: DateTime<Utc>) -> Result<String> {
    let Some(sent) = parse(created_at) else { return Ok(created_at.to_string()) };
    // A clock running ahead does not hold the end of the chat for the time it is ahead.
    let mut at = sent.min(now);
    if (now - at).num_seconds() <= LIVE_SECS {
        if let Some(last) = end_of(conn, chat_id, now)? {
            if last >= at { at = last + Duration::microseconds(1); }
        }
    }
    let own = |sql: &str, bound: &str| -> Result<Option<DateTime<Utc>>> {
        let v: Option<String> = conn.query_row(sql, params![chat_id, sender_id, created_at, bound], |r| r.get(0))?;
        Ok(v.as_deref().and_then(parse))
    };
    let after = own(
        "SELECT MAX(sort_at) FROM messages
         WHERE chat_id = ?1 AND sort_at >= ?4 AND sender_id = ?2 AND created_at < ?3",
        &text(at),
    )?;
    if let Some(prev) = after { at = prev + Duration::microseconds(1); }
    let before = own(
        "SELECT MIN(sort_at) FROM messages INDEXED BY idx_messages_chat_created
         WHERE chat_id = ?1 AND created_at > ?3 AND sender_id = ?2 AND ?4 <> ''",
        "-",
    )?;
    if let Some(next) = before.filter(|next| *next <= at) {
        let prev = own(
            "SELECT MAX(sort_at) FROM messages
             WHERE chat_id = ?1 AND sort_at < ?4 AND sort_at >= '' AND sender_id = ?2 AND created_at < ?3",
            &text(next),
        )?;
        let step = Duration::milliseconds(1);
        at = match prev {
            Some(prev) if next - prev < step * 2 => prev + (next - prev) / 2,
            _ => next - step,
        };
    }
    Ok(if at == sent { created_at.to_string() } else { text(at) })
}

/// The place of the chat's last row. Scheduled messages waiting for their time stand
/// beyond it.
fn end_of(conn: &Connection, chat_id: &str, now: DateTime<Utc>) -> Result<Option<DateTime<Utc>>> {
    let horizon = text(now + Duration::seconds(LIVE_SECS));
    let last: Option<String> = conn.query_row(
        "SELECT MAX(at) FROM (
            SELECT MAX(sort_at) AS at FROM messages WHERE chat_id = ?1 AND sort_at <= ?2
            UNION ALL
            SELECT MAX(created_at) FROM group_updates WHERE chat_id = ?1 AND created_at <= ?2)",
        params![chat_id, horizon],
        |r| r.get(0),
    )?;
    Ok(last.as_deref().and_then(parse))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::*;
    use crate::pool::DatabasePool;
    use crate::repositories::*;

    struct Chat { pool: Option<DatabasePool>, path: std::path::PathBuf, now: DateTime<Utc> }

    impl Chat {
        fn new() -> Self {
            let path = std::env::temp_dir().join(format!("alpha_place_{}.db", uuid::Uuid::new_v4()));
            let pool = DatabasePool::open(&path, "k").unwrap();
            ChatRepo::insert(&pool.connection(), &new_chat("c".into(), ChatType::Group, None, 0)).unwrap();
            for (n, who) in ["self", "bob", "eve"].into_iter().enumerate() {
                ContactRepo::insert(&pool.connection(), &new_contact(who.into(), None, vec![n as u8; 32], None)).unwrap();
            }
            Chat { pool: Some(pool), path, now: Utc::now() }
        }
        /// A message of `who`, dated `sent_ms` from now.
        fn add(&self, who: &str, name: &str, sent_ms: i64) {
            let conn = self.pool.as_ref().unwrap().connection();
            let mut m = new_message("c".into(), who.into(), MessageType::Text, Some(name.into()), None, None, None, None);
            m.id = name.into();
            m.created_at = (self.now + Duration::milliseconds(sent_ms)).to_rfc3339();
            MessageRepo::insert(&conn, &m).unwrap();
        }
        fn order(&self) -> String {
            let conn = self.pool.as_ref().unwrap().connection();
            let rows = MessageRepo::get_by_chat(&conn, "c", 100, 0).unwrap();
            rows.into_iter().map(|m| m.id).collect::<Vec<_>>().join(" ")
        }
    }

    impl Drop for Chat {
        fn drop(&mut self) {
            self.pool.take();
            let _ = std::fs::remove_file(&self.path);
        }
    }

    #[test]
    fn a_late_clock_does_not_put_a_new_message_above_the_last() {
        let c = Chat::new();
        c.add("self", "a1", -100);
        c.add("bob", "b1", -40_000);
        c.add("self", "a2", -50);
        c.add("bob", "b2", -39_000);
        assert_eq!(c.order(), "a1 b1 a2 b2");
    }

    #[test]
    fn a_clock_ahead_does_not_hold_the_end() {
        let c = Chat::new();
        c.add("bob", "b1", 90_000);
        c.add("self", "a1", 0);
        c.add("bob", "b2", 91_000);
        c.add("self", "a2", 0);
        assert_eq!(c.order(), "b1 a1 b2 a2");
    }

    #[test]
    fn one_sender_keeps_their_order_when_relays_swap_messages() {
        let c = Chat::new();
        c.add("bob", "b4", -10);
        c.add("eve", "e1", -5);
        c.add("bob", "b1", -40);
        c.add("bob", "b3", -20);
        c.add("bob", "b2", -30);
        assert_eq!(c.order(), "b1 b2 b3 b4 e1");
    }

    #[test]
    fn missed_messages_go_where_their_time_says() {
        let c = Chat::new();
        let hour = 3_600_000;
        c.add("bob", "b1", -3 * hour);
        c.add("self", "a1", -hour);
        c.add("eve", "e1", -2 * hour);
        assert_eq!(c.order(), "b1 e1 a1");
    }

    #[test]
    fn paging_follows_the_places() {
        let c = Chat::new();
        for i in 0..9 {
            if i % 2 == 0 { c.add("self", &format!("m{i}"), i) } else { c.add("bob", &format!("m{i}"), i - 60_000) }
        }
        let conn = c.pool.as_ref().unwrap().connection();
        let mut held = MessageRepo::get_by_chat(&conn, "c", 2, 0).unwrap();
        loop {
            let first = held.first().unwrap().clone();
            let page = MessageRepo::get_before(&conn, "c", &first.created_at, &first.id, 2).unwrap();
            if page.is_empty() { break; }
            held = page.into_iter().chain(held).collect();
        }
        let ids: Vec<_> = held.iter().map(|m| m.id.as_str()).collect();
        assert_eq!(ids, ["m0", "m1", "m2", "m3", "m4", "m5", "m6", "m7", "m8"]);
        let since = MessageRepo::get_since(&conn, "c", &held[3].created_at, "m3", 100).unwrap();
        assert_eq!(since.len(), 6);
        assert_eq!(MessageRepo::rank_from_newest(&conn, "c", "m3").unwrap(), Some(5));
        assert_eq!(MessageRepo::latest_in_chat(&conn, "c").unwrap().unwrap().id, "m8");
        // Read up to m3: everything above it, whatever its clock says.
        assert_eq!(MessageRepo::unread_incoming_ids(&conn, "c", Some("m3")).unwrap(), ["m1", "m3"]);
    }
}
