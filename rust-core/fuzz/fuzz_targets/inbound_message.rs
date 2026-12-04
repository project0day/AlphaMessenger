//! A peer's decrypted message: whatever the bytes, parsing and checking must not panic.
#![no_main]
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let Ok(msg) = alpha_messages::deserialize(data) else { return };
    if alpha_messages::validate_inbound(&msg).is_err() { return; }
    let _ = alpha_messages::validate(&msg);
    let _ = msg.id();
    let _ = msg.seq();
    let _ = msg.thread();
    for one in msg.expand_deletes() {
        let _ = alpha_messages::validate(&one);
    }
    let bytes = alpha_messages::serialize(&msg).expect("a parsed message serializes");
    alpha_messages::deserialize(&bytes).expect("a serialized message parses back");
});
