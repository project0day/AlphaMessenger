//! Membership rules every receiver enforces before merging a commit.
//!
//! There is no server to hold a group's access control, so each member checks
//! a commit against the rules the senders follow: anyone may update their own
//! leaf, leave, or add and remove phones of their own; only the group's owner
//! changes who else is in it. A direct chat has no owner: there nobody changes
//! the other side's leaves.

use std::sync::Arc;

use alpha_database::models::ChatType;
use alpha_database::{ChatRepo, DatabasePool};
use alpha_mls::leaf_binding::{self, LeafVerdict};
use alpha_mls::{CommitPolicy, CommitView, LeafRef};

pub(super) fn membership_policy(db: Arc<DatabasePool>) -> CommitPolicy {
    Box::new(move |group_id: &[u8], view: &CommitView| judge(&db, &hex::encode(group_id), view))
}

fn judge(db: &DatabasePool, chat_id: &str, view: &CommitView) -> Result<(), String> {
    let committer = view.committer.as_ref().ok_or("not made by a member")?;
    if view.other_proposals {
        return Err("changes the group beyond its members".into());
    }
    if view.added.is_empty() && view.removed.is_empty() {
        return Ok(());
    }
    let conn = db.connection();
    let owner_of = |leaf: &LeafRef| match leaf_binding::check(&leaf.credential, &leaf.signature_key) {
        LeafVerdict::Bound(pk) => Some(hex::encode(pk)),
        LeafVerdict::Legacy => alpha_database::policy::sender_pubkey(&conn, chat_id, &hex::encode(&leaf.signature_key)),
        LeafVerdict::Forged => None,
    };
    let actor = owner_of(committer).ok_or("made by a leaf with no known owner")?;
    let own_phones = view.removed.iter().chain(&view.added)
        .all(|leaf| leaf == committer || owner_of(leaf).as_deref() == Some(actor.as_str()));
    if own_phones {
        return Ok(());
    }
    let group = ChatRepo::get(&conn, chat_id).ok().flatten()
        .map(|c| matches!(c.chat_type, ChatType::Group))
        .ok_or("no such chat")?;
    if !group {
        return Err("changes the other side of a direct chat".into());
    }
    match alpha_database::group_roles::effective_owner(&conn, chat_id) {
        Some(owner) if owner == actor => Ok(()),
        Some(_) => Err("membership changed by someone other than the owner".into()),
        // Groups from before owners were recorded: senders allow anyone there too.
        None => Ok(()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use alpha_database::KeyValueRepo;

    fn leaf(keys: &nostr::Keys, sig: u8) -> LeafRef {
        LeafRef { credential: leaf_binding::bind(keys, &[sig; 32]), signature_key: vec![sig; 32] }
    }

    fn setup(kind: ChatType, owner: Option<&nostr::Keys>) -> (DatabasePool, String) {
        let path = std::env::temp_dir().join(format!("policy-{}.db", uuid::Uuid::new_v4()));
        let db = DatabasePool::open(&path, "k").unwrap();
        let chat_id = "ab".repeat(16);
        let conn = db.connection();
        ChatRepo::insert(&conn, &alpha_database::new_chat(chat_id.clone(), kind, None, 0)).unwrap();
        if let Some(o) = owner {
            KeyValueRepo::set(&conn, &format!("group_owner:{chat_id}"), &o.public_key().to_hex()).unwrap();
        }
        drop(conn);
        (db, chat_id)
    }

    fn view(committer: &LeafRef, added: Vec<LeafRef>, removed: Vec<LeafRef>) -> CommitView {
        CommitView { committer: Some(committer.clone()), added, removed, other_proposals: false }
    }

    #[test]
    fn only_the_owner_changes_who_is_in_a_group() {
        let (owner, member, other) = (nostr::Keys::generate(), nostr::Keys::generate(), nostr::Keys::generate());
        let (db, chat) = setup(ChatType::Group, Some(&owner));
        let (o, m, x) = (leaf(&owner, 1), leaf(&member, 2), leaf(&other, 3));
        assert!(judge(&db, &chat, &view(&o, vec![x.clone()], vec![m.clone()])).is_ok());
        assert!(judge(&db, &chat, &view(&m, vec![], vec![o.clone()])).is_err());
        assert!(judge(&db, &chat, &view(&m, vec![x.clone()], vec![])).is_err());
    }

    #[test]
    fn anyone_leaves_updates_and_manages_their_own_phones() {
        let (owner, member) = (nostr::Keys::generate(), nostr::Keys::generate());
        let (db, chat) = setup(ChatType::Group, Some(&owner));
        let m = leaf(&member, 2);
        assert!(judge(&db, &chat, &view(&m, vec![], vec![m.clone()])).is_ok());
        assert!(judge(&db, &chat, &view(&m, vec![], vec![])).is_ok());
        assert!(judge(&db, &chat, &view(&m, vec![leaf(&member, 4)], vec![leaf(&member, 5)])).is_ok());
    }

    #[test]
    fn a_direct_chat_side_never_touches_the_other_side() {
        let (a, b) = (nostr::Keys::generate(), nostr::Keys::generate());
        let (db, chat) = setup(ChatType::Direct, None);
        let (la, lb) = (leaf(&a, 1), leaf(&b, 2));
        assert!(judge(&db, &chat, &view(&la, vec![], vec![lb.clone()])).is_err());
        assert!(judge(&db, &chat, &view(&la, vec![leaf(&a, 3)], vec![])).is_ok());
    }

    #[test]
    fn foreign_and_unusual_commits_are_refused() {
        let owner = nostr::Keys::generate();
        let (db, chat) = setup(ChatType::Group, Some(&owner));
        let o = leaf(&owner, 1);
        let mut v = view(&o, vec![], vec![]);
        v.other_proposals = true;
        assert!(judge(&db, &chat, &v).is_err());
        v.other_proposals = false;
        v.committer = None;
        assert!(judge(&db, &chat, &v).is_err());
    }
}
