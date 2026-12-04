//! A media reference from a peer's message, or a manifest fetched from a server.
#![no_main]
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let Ok(text) = std::str::from_utf8(data) else { return };
    let _ = alpha_media::pipeline::blob_ids_in_ref(text);
    if let Ok(r) = serde_json::from_str::<alpha_media::media_ref::MediaRef>(text) {
        let _ = r.is_external_manifest();
        let _ = serde_json::to_string(&r);
    }
});
