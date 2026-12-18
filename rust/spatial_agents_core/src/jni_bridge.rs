//! Android JNI bridge exposing `spatial_agents_core` to `com.spatialagents.app.ssh.NativeSshBridge`.

use std::ffi::c_void;
use std::sync::{Mutex, Once};
use std::thread;
use std::time::Duration;

use jni::objects::{JByteArray, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_VERSION_1_6};
use jni::{JNIEnv, JavaVM};
use serde::Serialize;

use crate::ssh::{PtyEvent, PtyHandle, SshAuthConfig, SshSession, StreamEvent, StreamHandle};

static INIT_LOGGER: Once = Once::new();
static LAST_ERROR: Mutex<Option<String>> = Mutex::new(None);

fn init_android_logging() {
    INIT_LOGGER.call_once(|| {
        android_logger::init_once(
            android_logger::Config::default()
                .with_max_level(log::LevelFilter::Info)
                .with_tag("spatial_agents_core"),
        );
    });
}

fn set_last_error(msg: Option<String>) {
    if let Ok(mut slot) = LAST_ERROR.lock() {
        *slot = msg;
    }
}

fn get_string(env: &mut JNIEnv, s: JString) -> String {
    if s.is_null() {
        return String::new();
    }
    env.get_string(&s).map(|js| js.into()).unwrap_or_default()
}

fn get_opt_string(env: &mut JNIEnv, s: JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    let val = get_string(env, s);
    if val.is_empty() {
        None
    } else {
        Some(val)
    }
}

fn make_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[derive(Serialize)]
struct ExecResponse {
    ok: bool,
    exit_code: i32,
    stdout: String,
    stderr: String,
    error: Option<String>,
}

#[no_mangle]
pub extern "system" fn JNI_OnLoad(_vm: JavaVM, _reserved: *mut c_void) -> jint {
    init_android_logging();
    JNI_VERSION_1_6
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeConnect(
    mut env: JNIEnv,
    _cls: JClass,
    host: JString,
    port: jint,
    username: JString,
    private_key_pem: JString,
    passphrase: JString,
    password: JString,
    expected_fingerprint: JString,
) -> jlong {
    init_android_logging();
    set_last_error(None);

    let cfg = SshAuthConfig {
        host: get_string(&mut env, host),
        port: port.clamp(1, 65535) as u16,
        username: get_string(&mut env, username),
        private_key_pem: get_opt_string(&mut env, private_key_pem),
        passphrase: get_opt_string(&mut env, passphrase),
        password: get_opt_string(&mut env, password),
        expected_fingerprint: get_opt_string(&mut env, expected_fingerprint),
    };

    match SshSession::connect(&cfg) {
        Ok(session) => Box::into_raw(Box::new(session)) as jlong,
        Err(err) => {
            log::error!("SSH connect failed: {err:#}");
            set_last_error(Some(format!("{err:#}")));
            0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeTakeLastError(
    mut env: JNIEnv,
    _cls: JClass,
) -> jstring {
    let err = LAST_ERROR
        .lock()
        .ok()
        .and_then(|mut g| g.take())
        .unwrap_or_default();
    make_jstring(&mut env, &err)
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeGetFingerprint(
    mut env: JNIEnv,
    _cls: JClass,
    handle_ptr: jlong,
) -> jstring {
    if handle_ptr == 0 {
        return make_jstring(&mut env, "");
    }
    let session = unsafe { &*(handle_ptr as *const SshSession) };
    let fp = session.host_fingerprint().unwrap_or("");
    make_jstring(&mut env, fp)
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeExec(
    mut env: JNIEnv,
    _cls: JClass,
    handle_ptr: jlong,
    command: JString,
    timeout_ms: jlong,
) -> jstring {
    let resp = if handle_ptr == 0 {
        ExecResponse {
            ok: false,
            exit_code: -1,
            stdout: String::new(),
            stderr: String::new(),
            error: Some("SSH session is not connected".to_string()),
        }
    } else {
        let session = unsafe { &*(handle_ptr as *const SshSession) };
        let cmd = get_string(&mut env, command);
        let timeout = Duration::from_millis(timeout_ms.max(500) as u64);
        match session.exec(&cmd, timeout) {
            Ok(out) => ExecResponse {
                ok: true,
                exit_code: out.exit_code,
                stdout: out.stdout,
                stderr: out.stderr,
                error: None,
            },
            Err(err) => ExecResponse {
                ok: false,
                exit_code: -1,
                stdout: String::new(),
                stderr: String::new(),
                error: Some(format!("{err:#}")),
            },
        }
    };

    let json = serde_json::to_string(&resp).unwrap_or_else(|_| {
        "{\"ok\":false,\"exit_code\":-1,\"stdout\":\"\",\"stderr\":\"\",\"error\":\"json encode failed\"}"
            .to_string()
    });
    make_jstring(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeStartStream(
    mut env: JNIEnv,
    _cls: JClass,
    handle_ptr: jlong,
    command: JString,
    callback: JObject,
) -> jlong {
    if handle_ptr == 0 || callback.is_null() {
        return 0;
    }
    let Ok(vm) = env.get_java_vm() else {
        return 0;
    };
    let Ok(cb_ref) = env.new_global_ref(callback) else {
        return 0;
    };

    let session = unsafe { &*(handle_ptr as *const SshSession) };
    let cmd = get_string(&mut env, command);

    let Ok((stream_handle, mut rx)) = session.spawn_line_stream(&cmd) else {
        return 0;
    };

    let _ = thread::Builder::new()
        .name("spatial-ssh-stream".into())
        .spawn(move || {
            let Ok(mut env) = vm.attach_current_thread() else {
                return;
            };
            while let Some(ev) = rx.blocking_recv() {
                match ev {
                    StreamEvent::Line(line) => {
                        if let Ok(jline) = env.new_string(line) {
                            let _ = env.call_method(
                                cb_ref.as_obj(),
                                "onLine",
                                "(Ljava/lang/String;)V",
                                &[JValue::Object(&jline)],
                            );
                            let _ = env.delete_local_ref(jline);
                        }
                    }
                    StreamEvent::Closed(err) => {
                        let jerr = err.and_then(|e| env.new_string(e).ok());
                        let null_obj = JObject::null();
                        let arg = match &jerr {
                            Some(s) => JValue::Object(s),
                            None => JValue::Object(&null_obj),
                        };
                        let _ = env.call_method(
                            cb_ref.as_obj(),
                            "onClosed",
                            "(Ljava/lang/String;)V",
                            &[arg],
                        );
                        if let Some(s) = jerr {
                            let _ = env.delete_local_ref(s);
                        }
                    }
                }
                if env.exception_check().unwrap_or(false) {
                    let _ = env.exception_describe();
                    let _ = env.exception_clear();
                }
            }
        });

    Box::into_raw(Box::new(stream_handle)) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeStopStream(
    _env: JNIEnv,
    _cls: JClass,
    stream_ptr: jlong,
) {
    if stream_ptr != 0 {
        let handle = unsafe { Box::from_raw(stream_ptr as *mut StreamHandle) };
        handle.stop();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeStartPty(
    mut env: JNIEnv,
    _cls: JClass,
    handle_ptr: jlong,
    command: JString,
    cols: jint,
    rows: jint,
    callback: JObject,
) -> jlong {
    if handle_ptr == 0 || callback.is_null() {
        return 0;
    }
    let Ok(vm) = env.get_java_vm() else {
        return 0;
    };
    let Ok(cb_ref) = env.new_global_ref(callback) else {
        return 0;
    };

    let session = unsafe { &*(handle_ptr as *const SshSession) };
    let cmd = get_string(&mut env, command);

    let Ok((pty_handle, mut rx)) = session.spawn_pty(&cmd, cols.max(20) as u32, rows.max(5) as u32)
    else {
        return 0;
    };

    let _ = thread::Builder::new()
        .name("spatial-ssh-pty".into())
        .spawn(move || {
            let Ok(mut env) = vm.attach_current_thread() else {
                return;
            };
            while let Some(ev) = rx.blocking_recv() {
                match ev {
                    PtyEvent::Data(bytes) => {
                        if let Ok(jbytes) = env.byte_array_from_slice(&bytes) {
                            let _ = env.call_method(
                                cb_ref.as_obj(),
                                "onData",
                                "([B)V",
                                &[JValue::Object(&jbytes)],
                            );
                            let _ = env.delete_local_ref(jbytes);
                        }
                    }
                    PtyEvent::Closed(err) => {
                        let jerr = err.and_then(|e| env.new_string(e).ok());
                        let null_obj = JObject::null();
                        let arg = match &jerr {
                            Some(s) => JValue::Object(s),
                            None => JValue::Object(&null_obj),
                        };
                        let _ = env.call_method(
                            cb_ref.as_obj(),
                            "onClosed",
                            "(Ljava/lang/String;)V",
                            &[arg],
                        );
                        if let Some(s) = jerr {
                            let _ = env.delete_local_ref(s);
                        }
                    }
                }
                if env.exception_check().unwrap_or(false) {
                    let _ = env.exception_describe();
                    let _ = env.exception_clear();
                }
            }
        });

    Box::into_raw(Box::new(pty_handle)) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeWritePty(
    env: JNIEnv,
    _cls: JClass,
    pty_ptr: jlong,
    data: JByteArray,
) -> jboolean {
    if pty_ptr == 0 || data.is_null() {
        return 0;
    }
    let Ok(bytes) = env.convert_byte_array(data) else {
        return 0;
    };
    let handle = unsafe { &*(pty_ptr as *const PtyHandle) };
    if handle.write(bytes) {
        1
    } else {
        0
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeResizePty(
    _env: JNIEnv,
    _cls: JClass,
    pty_ptr: jlong,
    cols: jint,
    rows: jint,
) -> jboolean {
    if pty_ptr == 0 {
        return 0;
    }
    let handle = unsafe { &*(pty_ptr as *const PtyHandle) };
    if handle.resize(cols.max(20) as u32, rows.max(5) as u32) {
        1
    } else {
        0
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeStopPty(
    _env: JNIEnv,
    _cls: JClass,
    pty_ptr: jlong,
) {
    if pty_ptr != 0 {
        let handle = unsafe { Box::from_raw(pty_ptr as *mut PtyHandle) };
        handle.close();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_spatialagents_app_ssh_NativeSshBridge_nativeDisconnect(
    _env: JNIEnv,
    _cls: JClass,
    handle_ptr: jlong,
) {
    if handle_ptr != 0 {
        let session = unsafe { Box::from_raw(handle_ptr as *mut SshSession) };
        session.disconnect();
    }
}
