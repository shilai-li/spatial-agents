//! Pure-Rust SSH control-plane core for Spatial Agents.
//!
//! Provides a persistent multiplexed `russh` session for running lightweight `herdr-core`
//! commands (`ls --json`, `get`, `read`, `send`, `keys`, `interrupt`) and streaming
//! `herdr-core events --json` lines to Kotlin over JNI.

pub mod ssh;

#[cfg(target_os = "android")]
pub mod jni_bridge;
