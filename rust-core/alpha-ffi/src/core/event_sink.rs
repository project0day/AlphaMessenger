//! What the core does with a processed event, whichever path received it: the
//! live listener, the background catch-up or the foreground one. One place, so
//! a change (a ban, a deletion, a profile) never lands on one path only.

use super::*;

/// The core's shared state an event may touch; owned, so a spawned task can
/// keep it.
#[derive(Clone)]
pub(super) struct EventSink {
    db: Arc<DatabasePool>,
    mls: Arc<TrackedMutex<MlsSessionManager<openmls_rust_crypto::OpenMlsRustCrypto>>>,
    identity: Arc<TrackedMutex<Option<DualIdentity>>>,
    transport: Arc<NostrRelayClient>,
    callback: CallbackDispatcher,
    events: Arc<UnifiedEventDispatcher>,
    media: Arc<MediaPipeline>,
    avatars_dir: std::path::PathBuf,
    profile_sem: Arc<tokio::sync::Semaphore>,
}

impl AlphaMessengerCore {
    pub(super) fn event_sink(&self) -> EventSink {
        EventSink {
            db: Arc::clone(&self.db),
            mls: Arc::clone(&self.mls_session),
            identity: Arc::clone(&self.identity),
            transport: Arc::clone(&self.transport),
            callback: self.callback.clone(),
            events: Arc::clone(&self.event_dispatcher),
            media: Arc::clone(&self.media_pipeline),
            avatars_dir: self.contact_avatars_dir.clone(),
            profile_sem: Arc::clone(&self.profile_dl_sem),
        }
    }
}

impl EventSink {
    /// Sends the "delivered" receipts (one per chat), then applies each event.
    /// Returns what depends on the path: forks, acks and resend requests.
    /// Must run with no core lock held: callbacks reach the app.
    pub(super) fn deliver(&self, events: Vec<ProcessedEvent>) -> Vec<ProcessedEvent> {
        send_delivered(&self.db, &self.mls, &self.identity, &self.transport, received_by_chat(&events));
        events.into_iter().filter_map(|ev| self.apply(ev)).collect()
    }

    fn apply(&self, ev: ProcessedEvent) -> Option<ProcessedEvent> {
        let cb = &self.callback;
        match ev {
            ProcessedEvent::NewMessage { chat_id, message, .. } => {
                let json = serde_json::to_string(&message).unwrap_or_default();
                self.events.emit(CoreEvent::MessageReceived { chat_id, message_json: json });
            }
            ProcessedEvent::DeliveredReceived { chat_id, sender_id, message_ids } => {
                apply_delivered(&self.db, &self.mls, cb, &chat_id, &sender_id, &message_ids);
            }
            // The transport directory needs membership and the epoch; never a chat event.
            ProcessedEvent::DirectoryReceived { chat_id, sender_id, version, revision, entries } => {
                if let Ok(gid) = hex::decode(&chat_id) {
                    apply_group_directory_raw(&self.db, &self.mls, &self.identity, &gid, &sender_id, version, revision, &entries);
                }
            }
            ProcessedEvent::SecretChatSignal { chat_id, sender_id, invite_id, step, data } => {
                let ctx = secret_chat::Ctx {
                    db: &self.db, mls: &self.mls, identity: &self.identity,
                    transport: &self.transport, callback: cb,
                };
                secret_chat::on_signal(&ctx, &chat_id, &sender_id, &invite_id, &step, &data);
            }
            ProcessedEvent::NewChat { group_id } => cb.on_chat_created(&group_id, "group"),
            ProcessedEvent::MemberAdded { chat_id, member } => cb.on_member_added(&chat_id, &member),
            ProcessedEvent::MemberRemoved { chat_id, member } => cb.on_member_removed(&chat_id, &member),
            ProcessedEvent::EpochAdvanced { chat_id, new_epoch } => {
                tracing::debug!("chat {} epoch -> {}", chat_id, new_epoch);
            }
            ProcessedEvent::ReadSignalReceived { target_id, .. } => cb.on_delivery_update(&target_id, "read"),
            ProcessedEvent::ChatStateReceived { chat_id, sender_id, state, thread, age_ms } => {
                let own = own_sig_raw(&self.identity, &chat_id);
                if let Some(state) = crate::rooms::route(&own, &chat_id, &sender_id, &state) {
                    cb.on_chat_state(&chat_id, &sender_id, &state, &thread, age_ms);
                }
            }
            ProcessedEvent::ProfileUpdated {
                sender_id, avatar_ref, avatar_dl_hash, cover_ref, cover_dl_hash, video_ref, video_dl_hash, ..
            } => {
                cb.on_peer_profile_updated(&sender_id);
                if !avatar_ref.is_empty() || !cover_ref.is_empty() || !video_ref.is_empty() {
                    runtime().spawn(download_peer_profile_media(
                        Arc::clone(&self.db), Arc::clone(&self.media), cb.clone(),
                        self.avatars_dir.clone(), Arc::clone(&self.profile_sem),
                        sender_id, avatar_ref, avatar_dl_hash, cover_ref, cover_dl_hash,
                        video_ref, video_dl_hash,
                    ));
                }
            }
            ProcessedEvent::ChatMetadataUpdated { chat_id } => cb.on_chat_metadata_updated(&chat_id),
            ProcessedEvent::MemberBanned { chat_id, target_pubkey, reason } => {
                if who_in_raw(&self.identity, &chat_id).map(|(h, _)| h) == Some(target_pubkey) {
                    apply_ban_raw(&self.db, &self.mls, &chat_id, &reason);
                }
                cb.on_chat_metadata_updated(&chat_id);
            }
            ProcessedEvent::ChatDisbanded { chat_id } => {
                apply_disband_raw(&self.db, &self.mls, &chat_id);
                cb.on_chat_metadata_updated(&chat_id);
            }
            ProcessedEvent::ChatDeletedByPeer { chat_id } => {
                wipe_direct_raw(&self.db, &self.mls, &chat_id);
                cb.on_chat_metadata_updated(&chat_id);
            }
            // Our profile into that one chat, so its names and avatars fill in.
            ProcessedEvent::ProfileRequested { chat_id, .. } => {
                reply_profile_into_chat_raw(&self.db, &self.mls, &self.identity, (*self.transport).clone(), &chat_id);
            }
            // The owner answers (no-op for everyone else) with roles, metadata and permissions.
            ProcessedEvent::RoleSyncRequested { chat_id } => {
                publish_role_snapshot_raw(&self.db, &self.mls, &self.identity, (*self.transport).clone(), &chat_id, false);
                broadcast_current_metadata_raw(&self.db, &self.mls, &self.identity, (*self.transport).clone(), &chat_id);
                broadcast_current_permissions_raw(&self.db, &self.mls, &self.identity, (*self.transport).clone(), &chat_id);
            }
            ProcessedEvent::JoinRequested { chat_id, requester_npub, token } => {
                if devices_token(&token) {
                    cb.on_devices_event("inbox");
                } else if AlphaMessengerCore::claim_join_request(&self.db, &chat_id, &token, &requester_npub) {
                    cb.on_join_requested(&chat_id, &requester_npub, &token);
                }
            }
            ProcessedEvent::DeviceSync => cb.on_devices_event("inbox"),
            ProcessedEvent::MemberLeaveRequested { chat_id, leaver_pubkey } => {
                let npub = nostr::PublicKey::from_hex(&leaver_pubkey).ok()
                    .and_then(|p| nostr::nips::nip19::ToBech32::to_bech32(&p).ok())
                    .unwrap_or(leaver_pubkey);
                cb.on_member_leave_requested(&chat_id, &npub);
            }
            ProcessedEvent::DuplicateReceived { chat_id } => {
                tracing::debug!(target: "DELIVERY", "DUP chat={}", chat_id);
            }
            other @ (ProcessedEvent::ForkDetected { .. }
                | ProcessedEvent::DeliveryAckReceived { .. }
                | ProcessedEvent::ResendRequested { .. }) => return Some(other),
        }
        None
    }
}
