//! Multiplexed pure-Rust `russh` client with TOFU host-key pinning, command execution,
//! and line-oriented stdout streaming.

use std::sync::{Arc, Mutex};
use std::time::Duration;

use anyhow::{bail, Context, Result};
use russh::client::{self, AuthResult, Config as SshConfig, Handle, Handler};
use russh::keys::{decode_secret_key, HashAlg, PrivateKeyWithHashAlg, PublicKeyOrCertificate};
use russh::{ChannelMsg, Disconnect};
use serde::{Deserialize, Serialize};
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::runtime::Runtime;
use tokio::sync::{mpsc, oneshot};

/// Authentication and target parameters for an SSH session.
#[derive(Debug, Clone)]
pub struct SshAuthConfig {
    pub host: String,
    pub port: u16,
    pub username: String,
    pub private_key_pem: Option<String>,
    pub passphrase: Option<String>,
    pub password: Option<String>,
    /// Previously trusted SHA-256 host-key fingerprint (TOFU). Empty/None accepts on first use.
    pub expected_fingerprint: Option<String>,
}

/// Output captured from a single SSH `exec` channel.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ExecOutput {
    pub exit_code: i32,
    pub stdout: String,
    pub stderr: String,
}

/// Events emitted by a long-running SSH line stream (e.g. `herdr-core events --json`).
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum StreamEvent {
    Line(String),
    Closed(Option<String>),
}

/// Events emitted by an interactive SSH PTY session (e.g. `herdr-core attach --history 500 <t>`).
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PtyEvent {
    Data(Vec<u8>),
    Closed(Option<String>),
}

enum PtyControl {
    Write(Vec<u8>),
    Resize { cols: u32, rows: u32 },
    Close,
}

/// Bidirectional handle for writing keystrokes, resizing, and closing an interactive SSH PTY.
pub struct PtyHandle {
    ctrl_tx: mpsc::UnboundedSender<PtyControl>,
}

impl PtyHandle {
    pub fn write(&self, data: Vec<u8>) -> bool {
        self.ctrl_tx.send(PtyControl::Write(data)).is_ok()
    }

    pub fn resize(&self, cols: u32, rows: u32) -> bool {
        self.ctrl_tx
            .send(PtyControl::Resize {
                cols: cols.clamp(20, 400),
                rows: rows.clamp(5, 200),
            })
            .is_ok()
    }

    pub fn close(self) {
        let _ = self.ctrl_tx.send(PtyControl::Close);
    }
}

/// Evaluates Trust-On-First-Use (TOFU) host-key pinning.
///
/// Returns `true` when `expected` is `None` or blank (first connection) or matches `actual`.
pub fn verify_tofu_fingerprint(expected: Option<&str>, actual: &str) -> bool {
    match expected.map(str::trim).filter(|s| !s.is_empty()) {
        Some(pinned) => pinned == actual,
        None => true,
    }
}

/// Safely quotes a single shell argument for POSIX `sh`.
pub fn shell_single_quote(arg: &str) -> String {
    let mut out = String::with_capacity(arg.len() + 2);
    out.push('\'');
    for ch in arg.chars() {
        if ch == '\'' {
            out.push_str("'\"'\"'");
        } else {
            out.push(ch);
        }
    }
    out.push('\'');
    out
}

struct SshClientHandler {
    expected_fingerprint: Option<String>,
    observed_fingerprint: Arc<Mutex<Option<String>>>,
}

impl Handler for SshClientHandler {
    type Error = russh::Error;

    async fn check_server_key(
        &mut self,
        server_public_key: &PublicKeyOrCertificate,
    ) -> Result<bool, Self::Error> {
        let fp = server_public_key
            .public_key()
            .fingerprint(HashAlg::Sha256)
            .to_string();
        if let Ok(mut slot) = self.observed_fingerprint.lock() {
            *slot = Some(fp.clone());
        }
        let trusted = verify_tofu_fingerprint(self.expected_fingerprint.as_deref(), &fp);
        if trusted {
            tracing::info!(fingerprint = %fp, "SSH host key accepted");
        } else {
            tracing::error!(
                expected = ?self.expected_fingerprint,
                actual = %fp,
                "SSH host key mismatch; refusing connection"
            );
        }
        Ok(trusted)
    }
}

/// Persistent multiplexed SSH session backed by a dedicated Tokio runtime.
pub struct SshSession {
    runtime: Arc<Runtime>,
    handle: Arc<Handle<SshClientHandler>>,
    host_fingerprint: Option<String>,
}

/// Cancellation handle for an active SSH line stream.
pub struct StreamHandle {
    cancel_tx: Option<oneshot::Sender<()>>,
}

impl StreamHandle {
    pub fn stop(mut self) {
        if let Some(tx) = self.cancel_tx.take() {
            let _ = tx.send(());
        }
    }
}

impl SshSession {
    /// Connects and authenticates a persistent SSH session.
    pub fn connect(cfg: &SshAuthConfig) -> Result<Self> {
        if cfg.host.trim().is_empty() {
            bail!("SSH host cannot be empty");
        }
        if cfg.username.trim().is_empty() {
            bail!("SSH username cannot be empty");
        }

        let runtime = Arc::new(
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(2)
                .enable_all()
                .thread_name("spatial-ssh")
                .build()
                .context("failed to build Tokio runtime for SSH")?,
        );

        let (handle, host_fingerprint) = runtime.block_on(connect_async(cfg))?;
        Ok(Self {
            runtime,
            handle: Arc::new(handle),
            host_fingerprint,
        })
    }

    pub fn host_fingerprint(&self) -> Option<&str> {
        self.host_fingerprint.as_deref()
    }

    /// Executes a command on a new multiplexed SSH session channel and returns stdout/stderr/exit code.
    pub fn exec(&self, command: &str, timeout: Duration) -> Result<ExecOutput> {
        let handle = self.handle.clone();
        let cmd = command.to_string();
        self.runtime.block_on(exec_async(handle, cmd, timeout))
    }

    /// Starts a streaming SSH exec command and yields stdout lines until EOF, error, or cancellation.
    pub fn spawn_line_stream(
        &self,
        command: &str,
    ) -> Result<(StreamHandle, mpsc::UnboundedReceiver<StreamEvent>)> {
        let (event_tx, event_rx) = mpsc::unbounded_channel();
        let (cancel_tx, mut cancel_rx) = oneshot::channel();
        let handle = self.handle.clone();
        let cmd = command.to_string();

        self.runtime.spawn(async move {
            let channel = match tokio::time::timeout(
                Duration::from_secs(10),
                handle.channel_open_session(),
            )
            .await
            {
                Ok(Ok(ch)) => ch,
                Ok(Err(e)) => {
                    let _ = event_tx.send(StreamEvent::Closed(Some(format!(
                        "failed to open SSH stream channel: {e}"
                    ))));
                    return;
                }
                Err(_) => {
                    let _ = event_tx.send(StreamEvent::Closed(Some(
                        "timed out opening SSH stream channel".to_string(),
                    )));
                    return;
                }
            };

            if let Err(e) = channel.exec(true, cmd.as_str()).await {
                let _ = event_tx.send(StreamEvent::Closed(Some(format!(
                    "failed to exec stream command: {e}"
                ))));
                return;
            }

            let stream = channel.into_stream();
            let mut reader = BufReader::new(stream).lines();

            loop {
                tokio::select! {
                    _ = &mut cancel_rx => {
                        let _ = event_tx.send(StreamEvent::Closed(None));
                        break;
                    }
                    next = reader.next_line() => {
                        match next {
                            Ok(Some(line)) => {
                                if event_tx.send(StreamEvent::Line(line)).is_err() {
                                    break;
                                }
                            }
                            Ok(None) => {
                                let _ = event_tx.send(StreamEvent::Closed(None));
                                break;
                            }
                            Err(e) => {
                                let _ = event_tx.send(StreamEvent::Closed(Some(format!(
                                    "SSH stream read error: {e}"
                                ))));
                                break;
                            }
                        }
                    }
                }
            }
        });

        Ok((
            StreamHandle {
                cancel_tx: Some(cancel_tx),
            },
            event_rx,
        ))
    }

    /// Starts an interactive bidirectional SSH PTY session (`xterm-256color`) executing
    /// `command` (e.g. `herdr-core attach --history 500 t2d`), streaming raw VT100/ANSI bytes
    /// and accepting stdin writes + window resizes.
    pub fn spawn_pty(
        &self,
        command: &str,
        cols: u32,
        rows: u32,
    ) -> Result<(PtyHandle, mpsc::UnboundedReceiver<PtyEvent>)> {
        let (event_tx, event_rx) = mpsc::unbounded_channel();
        let (ctrl_tx, mut ctrl_rx) = mpsc::unbounded_channel();
        let handle = self.handle.clone();
        let cmd = command.to_string();
        let init_cols = cols.clamp(20, 400);
        let init_rows = rows.clamp(5, 200);

        self.runtime.spawn(async move {
            let mut channel = match tokio::time::timeout(
                Duration::from_secs(10),
                handle.channel_open_session(),
            )
            .await
            {
                Ok(Ok(ch)) => ch,
                Ok(Err(e)) => {
                    let _ = event_tx.send(PtyEvent::Closed(Some(format!(
                        "failed to open SSH PTY channel: {e}"
                    ))));
                    return;
                }
                Err(_) => {
                    let _ = event_tx.send(PtyEvent::Closed(Some(
                        "timed out opening SSH PTY channel".to_string(),
                    )));
                    return;
                }
            };

            if let Err(e) = channel
                .request_pty(false, "xterm-256color", init_cols, init_rows, 0, 0, &[])
                .await
            {
                let _ = event_tx.send(PtyEvent::Closed(Some(format!(
                    "failed to request SSH PTY: {e}"
                ))));
                return;
            }

            if let Err(e) = channel.exec(true, cmd.as_str()).await {
                let _ = event_tx.send(PtyEvent::Closed(Some(format!(
                    "failed to exec PTY command: {e}"
                ))));
                return;
            }

            loop {
                tokio::select! {
                    ctrl = ctrl_rx.recv() => {
                        match ctrl {
                            Some(PtyControl::Write(bytes)) => {
                                if !bytes.is_empty() {
                                    if let Err(e) = channel.data(&bytes[..]).await {
                                        let _ = event_tx.send(PtyEvent::Closed(Some(format!(
                                            "SSH PTY write error: {e}"
                                        ))));
                                        break;
                                    }
                                }
                            }
                            Some(PtyControl::Resize { cols, rows }) => {
                                let _ = channel.window_change(cols, rows, 0, 0).await;
                            }
                            Some(PtyControl::Close) | None => {
                                let _ = channel.eof().await;
                                let _ = channel.close().await;
                                let _ = event_tx.send(PtyEvent::Closed(None));
                                break;
                            }
                        }
                    }
                    msg = channel.wait() => {
                        match msg {
                            Some(ChannelMsg::Data { data }) => {
                                if event_tx.send(PtyEvent::Data(data.to_vec())).is_err() {
                                    break;
                                }
                            }
                            Some(ChannelMsg::ExtendedData { data, ext }) if ext == 1 => {
                                if event_tx.send(PtyEvent::Data(data.to_vec())).is_err() {
                                    break;
                                }
                            }
                            Some(ChannelMsg::Eof) | Some(ChannelMsg::Close) | None => {
                                let _ = event_tx.send(PtyEvent::Closed(None));
                                break;
                            }
                            _ => {}
                        }
                    }
                }
            }
        });

        Ok((PtyHandle { ctrl_tx }, event_rx))
    }

    /// Gracefully disconnects the underlying SSH session.
    pub fn disconnect(self) {
        let handle = self.handle.clone();
        let _ = self.runtime.block_on(async move {
            let _ = tokio::time::timeout(
                Duration::from_secs(2),
                handle.disconnect(Disconnect::ByApplication, "closed", "en"),
            )
            .await;
        });
    }
}

async fn connect_async(cfg: &SshAuthConfig) -> Result<(Handle<SshClientHandler>, Option<String>)> {
    let addr = format!("{}:{}", cfg.host, cfg.port);
    let ssh_config = SshConfig {
        nodelay: true,
        keepalive_interval: Some(Duration::from_secs(15)),
        keepalive_max: 3,
        inactivity_timeout: Some(Duration::from_secs(90)),
        ..SshConfig::default()
    };

    let observed_fingerprint = Arc::new(Mutex::new(None));
    let handler = SshClientHandler {
        expected_fingerprint: cfg.expected_fingerprint.clone(),
        observed_fingerprint: observed_fingerprint.clone(),
    };

    let mut session = tokio::time::timeout(
        Duration::from_secs(15),
        client::connect(Arc::new(ssh_config), (cfg.host.as_str(), cfg.port), handler),
    )
    .await
    .with_context(|| format!("SSH connect timed out for {addr}"))?
    .with_context(|| format!("SSH handshake failed for {addr}"))?;

    let mut authenticated = false;

    if let Some(pem) = cfg
        .private_key_pem
        .as_deref()
        .filter(|s| !s.trim().is_empty())
    {
        let pass = cfg.passphrase.as_deref().filter(|s| !s.is_empty());
        let key = decode_secret_key(pem, pass)
            .context("failed to decode SSH private key (check PEM format and passphrase)")?;
        let hash_alg = if key.algorithm().is_rsa() {
            session
                .best_supported_rsa_hash()
                .await
                .ok()
                .flatten()
                .flatten()
                .or(Some(HashAlg::Sha512))
        } else {
            None
        };
        let key_with_alg = PrivateKeyWithHashAlg::new(Arc::new(key), hash_alg);
        let res = session
            .authenticate_publickey(&cfg.username, key_with_alg)
            .await
            .context("SSH public-key authentication error")?;
        authenticated = matches!(res, AuthResult::Success);
    }

    if !authenticated {
        if let Some(pw) = cfg.password.as_deref().filter(|s| !s.is_empty()) {
            let res = session
                .authenticate_password(&cfg.username, pw)
                .await
                .context("SSH password authentication error")?;
            authenticated = matches!(res, AuthResult::Success);
        }
    }

    if !authenticated {
        bail!(
            "SSH authentication failed for {}@{}:{}",
            cfg.username,
            cfg.host,
            cfg.port
        );
    }

    let fp = observed_fingerprint.lock().ok().and_then(|g| g.clone());
    Ok((session, fp))
}

async fn exec_async(
    handle: Arc<Handle<SshClientHandler>>,
    command: String,
    timeout: Duration,
) -> Result<ExecOutput> {
    tokio::time::timeout(timeout, async move {
        let mut channel = handle
            .channel_open_session()
            .await
            .context("failed to open SSH exec channel")?;
        channel
            .exec(true, command.as_str())
            .await
            .with_context(|| format!("failed to exec remote command: {command}"))?;

        let mut stdout = Vec::new();
        let mut stderr = Vec::new();
        let mut exit_code: i32 = 0;

        while let Some(msg) = channel.wait().await {
            match msg {
                ChannelMsg::Data { data } => stdout.extend_from_slice(&data),
                ChannelMsg::ExtendedData { data, ext } if ext == 1 => {
                    stderr.extend_from_slice(&data)
                }
                ChannelMsg::ExitStatus { exit_status } => exit_code = exit_status as i32,
                ChannelMsg::Eof | ChannelMsg::Close => {}
                _ => {}
            }
        }

        Ok(ExecOutput {
            exit_code,
            stdout: String::from_utf8_lossy(&stdout).into_owned(),
            stderr: String::from_utf8_lossy(&stderr).into_owned(),
        })
    })
    .await
    .context("SSH exec command timed out")?
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tofu_accepts_first_use_and_exact_match_and_rejects_mismatch() {
        let fp = "SHA256:abcdef1234567890";
        assert!(verify_tofu_fingerprint(None, fp));
        assert!(verify_tofu_fingerprint(Some(""), fp));
        assert!(verify_tofu_fingerprint(Some("   "), fp));
        assert!(verify_tofu_fingerprint(Some(fp), fp));
        assert!(!verify_tofu_fingerprint(Some("SHA256:different"), fp));
    }

    #[test]
    fn shell_single_quote_escapes_embedded_quotes_and_spaces() {
        assert_eq!(shell_single_quote("simple"), "'simple'");
        assert_eq!(shell_single_quote("hello world"), "'hello world'");
        assert_eq!(
            shell_single_quote("don't panic"),
            "'don'\"'\"'t panic'"
        );
    }

    #[test]
    fn connect_rejects_blank_host_or_username() {
        let cfg = SshAuthConfig {
            host: "   ".into(),
            port: 22,
            username: "dev".into(),
            private_key_pem: None,
            passphrase: None,
            password: Some("secret".into()),
            expected_fingerprint: None,
        };
        assert!(SshSession::connect(&cfg).is_err());

        let cfg2 = SshAuthConfig {
            host: "127.0.0.1".into(),
            port: 22,
            username: "".into(),
            private_key_pem: None,
            passphrase: None,
            password: Some("secret".into()),
            expected_fingerprint: None,
        };
        assert!(SshSession::connect(&cfg2).is_err());
    }

    #[test]
    fn exec_output_roundtrips_json() {
        let out = ExecOutput {
            exit_code: 0,
            stdout: "{\"terminals\":[]}\n".into(),
            stderr: "".into(),
        };
        let encoded = serde_json::to_string(&out).unwrap();
        let decoded: ExecOutput = serde_json::from_str(&encoded).unwrap();
        assert_eq!(out, decoded);
    }

    #[test]
    fn pty_handle_forwards_write_resize_and_close_controls() {
        let (tx, mut rx) = mpsc::unbounded_channel();
        let handle = PtyHandle { ctrl_tx: tx };
        assert!(handle.write(b"ls\n".to_vec()));
        assert!(handle.resize(120, 40));
        handle.close();

        assert!(matches!(rx.try_recv(), Ok(PtyControl::Write(b)) if b == b"ls\n"));
        assert!(matches!(
            rx.try_recv(),
            Ok(PtyControl::Resize { cols: 120, rows: 40 })
        ));
        assert!(matches!(rx.try_recv(), Ok(PtyControl::Close)));
    }
}
