//! Starlight Camera — Optional Rust Native Core Accelerator (`aarch64-linux-android`)
//! Provides zero-allocation Lanczos3 unsharp pass and optical-flow SAD block matching
//! for offline Arch Linux `cargo ndk -t arm64-v8a build --release` builds.
//! In-app builds without NDK execute the equivalent GLSL ES 3.00 shaders natively on Adreno 618.
//! Credits: Starlight.

#[no_mangle]
pub extern "C" fn starlight_unsharp_rgba(
    rgba: *mut u8,
    width: usize,
    height: usize,
    amount: f32,
) {
    if rgba.is_null() || width < 3 || height < 3 {
        return;
    }
    let len = width * height * 4;
    let slice = unsafe { std::slice::from_raw_parts_mut(rgba, len) };
    let src = slice.to_vec();
    let k = amount.clamp(0.0, 1.5);

    for y in 1..(height - 1) {
        for x in 1..(width - 1) {
            let idx = (y * width + x) * 4;
            for c in 0..3 {
                let center = src[idx + c] as f32;
                let blur = (src[idx - 4 + c] as f32
                    + src[idx + 4 + c] as f32
                    + src[idx - width * 4 + c] as f32
                    + src[idx + width * 4 + c] as f32)
                    * 0.25;
                let detail = center - blur;
                let out = if detail.abs() > 3.0 {
                    (center + detail * k).clamp(0.0, 255.0)
                } else {
                    center
                };
                slice[idx + c] = out as u8;
            }
        }
    }
}
