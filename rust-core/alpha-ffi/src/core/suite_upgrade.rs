//! Key upkeep of a chat, done when it is opened and in a periodic pass over
//! all chats, so a chat left unopened still rotates.
//!
//! Suite move: MLS fixes a group's suite for life, so a direct chat made before
//! the post-quantum suite is rebuilt under its own id on the hybrid suite, at
//! an epoch past the old one, and the peer takes the Welcome as a re-key (the
//! path a recovery uses): the chat id, its history and everything keyed by it
//! stay.
//!
//! Rotation: a daily self-update gives our leaf fresh keys (post-compromise
//! security) and the new epoch moves the chat to new transport addresses.
//!
//! Either is made by one side only, never two commits at one epoch: in a direct
//! chat the smaller account key, in a group its owner. And only while the chat
//! is quiet; a message crossing a rotation still reads (past epochs are kept).

use super::*;
use alpha_database::devices as registry;

/// Chat id -> when we last looked at moving it (unix seconds).
const KV_UPGRADE_TRIED: &str = "suite_upgrade_tried:";
/// Chat id -> the move's Welcome, sent again until the peer surely has it.
const KV_UPGRADE_WELCOME: &str = "suite_upgrade_welcome:";
/// Chat id -> when our leaf's keys last rotated there (unix seconds).
const KV_ROTATED: &str = "keys_rotated:";
/// A peer offering no hybrid KeyPackage yet is asked again after this.
const RETRY_SECS: i64 = 6 * 3600;
const ROTATE_EVERY_SECS: i64 = 86400;
/// A busy chat rotates sooner: after this many messages, at most hourly.
const ROTATE_AFTER_MESSAGES: i64 = 100;
const ROTATE_MIN_SECS: i64 = 3600;
/// The chat must have been quiet this long (a message crossing a commit still
/// reads: past epochs are kept).
const QUIET_SECS: i64 = 2 * 60;
/// Past the old epoch, so a peer a few commits ahead still takes it as newer.
const EPOCH_MARGIN: u64 = 16;
const RESEND_EVERY_SECS: i64 = 3600;
const RESEND_FOR_SECS: i64 = 3 * 86400;
/// Commits one periodic pass may send.
const MAX_COMMITS_PER_PASS: u32 = 5;

/// What decides whether we may commit in a chat now.
struct Turn {
    direct: bool,
    /// Direct: the peer's account key.
    peer_hex: String,
}

impl AlphaMessengerCore {
    /// Whether the chat's keys are agreed with the post-quantum hybrid suite.
    pub fn chat_is_post_quantum(&self, chat_id: String) -> bool {
        let Ok(gid) = hex::decode(&chat_id) else { return false };
        self.mls_session.lock().ok()
            .and_then(|m| m.group_ciphersuite(&gid))
            .is_some_and(|s| s == alpha_mls::HYBRID_CIPHERSUITE)
    }

    /// A direct chat still on the classic suite moves to the hybrid one, else our
    /// keys there rotate (daily, sooner in a busy chat). Blocking (relay fetch); call off the main
    /// thread. True: a commit or a re-key went out.
    pub fn maintain_chat_keys(&self, chat_id: String) -> Result<bool, MessengerError> {
        let Ok(group_id) = hex::decode(&chat_id) else { return Ok(false) };
        let now = chrono::Utc::now().timestamp();
        self.resend_upgrade_welcome(&chat_id, &group_id, now);
        let Some(turn) = self.our_turn(&chat_id, now)? else { return Ok(false) };
        if turn.direct && self.upgrade_chat_suite(&chat_id, &group_id, &turn.peer_hex, now)? {
            return Ok(true);
        }
        self.rotate_chat_keys(&chat_id, &group_id, now)
    }

    /// Key upkeep of every chat, for the periodic background pass. At most
    /// [MAX_COMMITS_PER_PASS] commits go out per pass, so a long-idle install
    /// does not flood the relays. Blocking; call off the main thread.
    pub fn maintain_all_chat_keys(&self) -> u32 {
        let chats: Vec<String> = ChatRepo::list(&self.db.connection()).unwrap_or_default()
            .into_iter().map(|c| c.id).collect();
        let mut commits = 0u32;
        for chat_id in chats {
            if commits >= MAX_COMMITS_PER_PASS { break; }
            match self.maintain_chat_keys(chat_id) {
                Ok(true) => commits += 1,
                Ok(false) => {}
                Err(e) => tracing::debug!(target: "ACCOUNT", "key upkeep skipped a chat: {e}"),
            }
        }
        commits
    }

    /// Some when the chat is quiet and its commits are ours to make. Secret and
    /// persona chats are left alone: their traffic goes over their own connection.
    fn our_turn(&self, chat_id: &str, now: i64) -> Result<Option<Turn>, MessengerError> {
        if registry::linked() || crate::personas::get(chat_id).is_some() {
            return Ok(None);
        }
        let own_hex = self.own_hex_in(chat_id);
        let (kind, secret, last_at, role) = {
            let conn = self.db.connection();
            let kind = ChatRepo::get(&conn, chat_id).ok().flatten().map(|c| c.chat_type.as_str().to_string());
            let secret = KeyValueRepo::get(&conn, &format!("{}{chat_id}", alpha_database::secret_media::SECRET_CHAT_PREFIX))
                .ok().flatten().is_some();
            let last_at = MessageRepo::latest_in_chat(&conn, chat_id).ok().flatten()
                .and_then(|m| chrono::DateTime::parse_from_rfc3339(&m.created_at).ok())
                .map(|t| t.timestamp()).unwrap_or(0);
            let role = alpha_database::group_roles::role_of(&conn, chat_id, &own_hex);
            (kind, secret, last_at, role)
        };
        if secret || own_hex.is_empty() || now - last_at < QUIET_SECS {
            return Ok(None);
        }
        match kind.as_deref() {
            Some("direct") => {
                let peer_hex = self.peer_hex_for_chat(chat_id.to_string())?;
                Ok((!peer_hex.is_empty() && own_hex < peer_hex).then_some(Turn { direct: true, peer_hex }))
            }
            Some("group") if role == alpha_database::group_roles::ROLE_OWNER => {
                Ok(Some(Turn { direct: false, peer_hex: String::new() }))
            }
            _ => Ok(None),
        }
    }

    /// Fresh leaf keys by a self-update, daily or after [ROTATE_AFTER_MESSAGES]
    /// messages. The clock starts the first time a chat is seen, so an update
    /// does not rotate every chat at once.
    fn rotate_chat_keys(&self, chat_id: &str, group_id: &[u8], now: i64) -> Result<bool, MessengerError> {
        let key = format!("{KV_ROTATED}{chat_id}");
        let last = KeyValueRepo::get(&self.db.connection(), &key).ok().flatten().and_then(|v| v.parse::<i64>().ok());
        let Some(last) = last else {
            let _ = KeyValueRepo::set(&self.db.connection(), &key, &now.to_string());
            return Ok(false);
        };
        let age = now - last;
        if age < ROTATE_MIN_SECS { return Ok(false); }
        if age < ROTATE_EVERY_SECS && self.messages_since(chat_id, last) < ROTATE_AFTER_MESSAGES { return Ok(false); }
        let _ = KeyValueRepo::set(&self.db.connection(), &key, &now.to_string());

        let (commit, epoch) = {
            let mut mls = self.mls_session.lock()
                .map_err(|e| MessengerError::InternalError { description: e.to_string() })?;
            let c = mls.rotate_own_leaf(group_id)
                .map_err(|e| MessengerError::CryptoError { description: format!("rotate keys: {e}") })?;
            (c, mls.group_epoch(group_id).unwrap_or(0))
        };
        self.persist_mls_storage();
        let _ = ChatRepo::update(&self.db.connection(), chat_id, None, Some(epoch as i64));
        let keys = self.keys_in(chat_id)?;
        let envelope = MlsEnvelope::new(MlsMessageType::Commit, group_id.to_vec(), epoch, commit);
        let bridge = NostrMlsBridge::new((*self.transport).clone());
        runtime().spawn(async move {
            if let Err(e) = bridge.send_mls_message(&keys, &envelope, None, None).await {
                tracing::warn!(target: "ACCOUNT", "key rotation commit not sent: {e}");
            }
        });
        tracing::info!(target: "ACCOUNT", "keys rotated, epoch {epoch}");
        Ok(true)
    }

    fn messages_since(&self, chat_id: &str, since: i64) -> i64 {
        let Some(at) = chrono::DateTime::from_timestamp(since, 0) else { return 0 };
        self.db.connection().query_row(
            "SELECT COUNT(*) FROM messages WHERE chat_id = ?1 AND created_at > ?2",
            rusqlite::params![chat_id, at.to_rfc3339()],
            |r| r.get(0),
        ).unwrap_or(0)
    }

    /// Move a classic two-member direct chat onto the hybrid suite when the peer
    /// offers a hybrid KeyPackage. True: the chat was moved now.
    fn upgrade_chat_suite(&self, chat_id: &str, group_id: &[u8], peer_hex: &str, now: i64) -> Result<bool, MessengerError> {
        let classic_pair = self.mls_session.lock().ok()
            .and_then(|m| Some((m.group_ciphersuite(group_id)?, m.group_info(group_id)?.members.len())))
            .is_some_and(|(suite, members)| suite != alpha_mls::HYBRID_CIPHERSUITE && members == 2);
        let tried_key = format!("{KV_UPGRADE_TRIED}{chat_id}");
        let tried = KeyValueRepo::get(&self.db.connection(), &tried_key).ok().flatten()
            .and_then(|v| v.parse::<i64>().ok()).unwrap_or(0);
        if !classic_pair || now - tried < RETRY_SECS { return Ok(false); }
        let Ok(peer_pk) = nostr::PublicKey::from_hex(peer_hex) else { return Ok(false) };
        let _ = KeyValueRepo::set(&self.db.connection(), &tried_key, &now.to_string());

        let kps = match self.member_key_packages(&peer_pk, Some(alpha_mls::HYBRID_CIPHERSUITE)) {
            Ok(kps) => kps,
            Err(e) => {
                tracing::info!(target: "ACCOUNT", "suite upgrade: peer offers no hybrid KeyPackage yet ({e})");
                return Ok(false);
            }
        };
        let (_commit, welcome, epoch) = {
            let mut mls = self.mls_session.lock()
                .map_err(|e| MessengerError::InternalError { description: e.to_string() })?;
            mls.rebuild_direct_chat(group_id, &kps, EPOCH_MARGIN)
                .map_err(|e| MessengerError::CryptoError { description: format!("suite upgrade: {e}") })?
        };
        self.persist_mls_storage();
        self.bind_new_members(group_id, &[], peer_hex);
        {
            let conn = self.db.connection();
            let _ = ChatRepo::update(&conn, chat_id, None, Some(epoch as i64));
            let record = serde_json::json!({
                "welcome": hex::encode(&welcome),
                "epoch": epoch,
                "peer": peer_hex,
                "at": now,
                "sent": now,
            });
            let _ = KeyValueRepo::set(&conn, &format!("{KV_UPGRADE_WELCOME}{chat_id}"), &record.to_string());
            let _ = KeyValueRepo::set(&conn, &format!("{KV_ROTATED}{chat_id}"), &now.to_string());
        }
        self.send_upgrade_welcome(chat_id, group_id, epoch, welcome, peer_pk);
        tracing::info!(target: "ACCOUNT", "suite upgrade: chat moved to the hybrid suite at epoch {epoch}");
        Ok(true)
    }


    /// The move's Welcome again, at most hourly for a few days: one lost on the
    /// relays would leave the two sides on different groups. The peer drops a
    /// copy of a Welcome it already took.
    fn resend_upgrade_welcome(&self, chat_id: &str, group_id: &[u8], now: i64) {
        let key = format!("{KV_UPGRADE_WELCOME}{chat_id}");
        let Some(record) = KeyValueRepo::get(&self.db.connection(), &key).ok().flatten()
            .and_then(|v| serde_json::from_str::<serde_json::Value>(&v).ok()) else { return };
        let at = record["at"].as_i64().unwrap_or(0);
        let epoch = record["epoch"].as_u64().unwrap_or(0);
        let current = self.mls_session.lock().ok().and_then(|m| m.group_epoch(group_id));
        if now - at > RESEND_FOR_SECS || current != Some(epoch) {
            let _ = KeyValueRepo::delete(&self.db.connection(), &key);
            return;
        }
        if now - record["sent"].as_i64().unwrap_or(0) < RESEND_EVERY_SECS { return; }
        let (Some(welcome), Some(peer_pk)) = (
            record["welcome"].as_str().and_then(|w| hex::decode(w).ok()),
            record["peer"].as_str().and_then(|p| nostr::PublicKey::from_hex(p).ok()),
        ) else { return };
        let mut record = record;
        record["sent"] = serde_json::json!(now);
        let _ = KeyValueRepo::set(&self.db.connection(), &key, &record.to_string());
        self.send_upgrade_welcome(chat_id, group_id, epoch, welcome, peer_pk);
    }

    fn send_upgrade_welcome(&self, chat_id: &str, group_id: &[u8], epoch: u64, welcome: Vec<u8>, peer_pk: nostr::PublicKey) {
        let Ok(keys) = self.keys_in(chat_id) else { return };
        let envelope = MlsEnvelope::new(MlsMessageType::Welcome, group_id.to_vec(), epoch, welcome);
        let bridge = NostrMlsBridge::new((*self.transport).clone());
        runtime().spawn(async move {
            for attempt in 1..=3u32 {
                match bridge.send_mls_message(&keys, &envelope, Some(&peer_pk), None).await {
                    Ok(_) => return,
                    Err(e) => {
                        tracing::warn!(target: "ACCOUNT", "suite upgrade welcome attempt {attempt} failed: {e}");
                        tokio::time::sleep(std::time::Duration::from_secs(2 * attempt as u64)).await;
                    }
                }
            }
        });
        self.send_peer_wake_now(&[peer_pk.to_hex()]);
    }
}
