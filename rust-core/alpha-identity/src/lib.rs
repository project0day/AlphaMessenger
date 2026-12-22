//! # AlphaMessenger Identity Management
//!
//! This crate manages the dual-identity system for AlphaMessenger:
//!
//! - **Nostr identity** — secp256k1 keypair for transport-layer event signing
//!   and relay communication
//! - **MLS identity** — Ed25519 keypair with `BasicCredential` for group
//!   signing and MLS protocol operations
//!
//! Identity separation between the two layers is a critical design principle:
//! compromise of one layer does not affect the other.
//!
//! # Key Types
//!
//! - [`DualIdentity`] — The combined identity holder (start here)
//! - [`NostrIdentity`] — Nostr-specific identity
//! - [`MlsIdentity`] — MLS-specific identity

pub mod dual_identity;
pub mod error;
pub mod key_material;
pub mod mls_identity;
pub mod nostr_identity;

// Re-export the primary types
pub use dual_identity::{DualIdentity, SerializableDualIdentity};
pub use error::{IdentityError, MlsIdentityError, NostrIdentityError};
pub use key_material::{MlsKeyPair, NostrKeyPair};
pub use mls_identity::{MlsIdentity, MLS_CIPHERSUITE, SerializableMlsIdentity};
pub use nostr_identity::NostrIdentity;
