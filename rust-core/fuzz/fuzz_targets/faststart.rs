//! MP4 box walking on a received video file.
#![no_main]
use libfuzzer_sys::fuzz_target;

fuzz_target!(|data: &[u8]| {
    let _ = alpha_media::faststart::to_faststart(data);
});
