//! The outer MLS envelope of every event that reaches us from a relay.
#![no_main]
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    if let Ok(env) = alpha_transport::envelope::MlsEnvelope::from_bytes(data) {
        let back = alpha_transport::envelope::MlsEnvelope::from_bytes(&env.to_bytes());
        assert!(back.is_ok(), "an envelope we read must read back after writing");
    }
});
