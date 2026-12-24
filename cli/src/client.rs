use crate::config::Config;
use crate::progress::{human_bytes, Progress};
use crate::retry::{with_retry, NonRetryable};
use anyhow::{Context, Result};
use serde::Deserialize;
use std::path::Path;
use std::sync::{Arc, Mutex};
use std::time::Instant;

/// Chunk size the upload body is sliced into. This is what bounds progress
/// granularity: the counter can only advance once per chunk, so a huge chunk
/// would make the bar jump. 64 KiB keeps updates smooth without adding
/// meaningful per-chunk overhead.
const UPLOAD_CHUNK: usize = 64 * 1024;

/// Wraps an in-memory body as a stream that reports each chunk as it is handed
/// to the socket, so the caller can draw a progress bar.
///
/// Note what this measures: bytes accepted by the local socket buffer, not
/// bytes durably stored by the server. The two diverge on a slow link, which
/// is why the caller switches to a "waiting for server" message at 100% rather
/// than claiming the upload is done.
fn counting_body(bytes: Vec<u8>, progress: Arc<Mutex<Progress>>) -> reqwest::Body {
    let total_chunks = bytes.len().div_ceil(UPLOAD_CHUNK).max(1);
    let stream = futures_util::stream::iter((0..total_chunks).map(move |i| {
        let start = i * UPLOAD_CHUNK;
        let end = ((i + 1) * UPLOAD_CHUNK).min(bytes.len());
        let chunk = bytes::Bytes::copy_from_slice(&bytes[start..end]);
        if let Ok(mut p) = progress.lock() {
            p.add(chunk.len() as u64);
        }
        Ok::<_, std::io::Error>(chunk)
    }));
    reqwest::Body::wrap_stream(stream)
}

#[derive(Deserialize)]
struct PutResponse {
    share_key: String,
}

#[derive(Deserialize)]
pub struct ListItem {
    pub share_key: String,
    pub kind: String,
    pub raw_file_name: Option<String>,
    pub created_at: i64,
    pub expires_at: i64,
}

pub enum GetResult {
    Text(String),
    File { file_name: String, bytes: Vec<u8> },
}

#[derive(Deserialize)]
pub struct LinkResponse {
    pub token: String,
    pub expires_at: i64,
}

fn client() -> reqwest::Client {
    reqwest::Client::new()
}

fn put_url(cfg: &Config, key: Option<&str>, ttl: Option<i64>, public: Option<bool>) -> String {
    let base = match key {
        Some(k) => format!("{}/put/{}", cfg.server_url, k),
        None => format!("{}/put", cfg.server_url),
    };
    let mut query = vec![];
    if let Some(t) = ttl {
        query.push(format!("ttl_secs={t}"));
    }
    if let Some(p) = public {
        query.push(format!("public={p}"));
    }
    if query.is_empty() {
        base
    } else {
        format!("{base}?{}", query.join("&"))
    }
}

pub async fn put_content(
    cfg: &Config,
    key: Option<&str>,
    content: &[u8],
    ttl: Option<i64>,
    public: Option<bool>,
    verbose: bool,
) -> Result<String> {
    let url = put_url(cfg, key, ttl, public);
    if verbose {
        eprintln!(
            "[1/3] POST {url}  (kind=text, size={}, ttl={}, public={})",
            human_bytes(content.len() as u64),
            ttl.map(|v| format!("{v}s")).unwrap_or_else(|| "default".to_string()),
            public.unwrap_or(true),
        );
        eprintln!("[2/3] uploading...");
    }

    let started = Instant::now();
    let progress = Arc::new(Mutex::new(Progress::new(content.len() as u64)));
    let resp: Result<(reqwest::StatusCode, PutResponse)> = with_retry(|| async {
        // Each attempt re-sends from byte 0, so the bar has to start over too.
        if let Ok(mut p) = progress.lock() {
            p.reset();
        }
        let body = counting_body(content.to_vec(), progress.clone());
        let resp = client()
            .post(&url)
            .header("X-API-Key", &cfg.api_key)
            .header("Content-Type", "text/plain")
            .header(reqwest::header::CONTENT_LENGTH, content.len())
            .body(body)
            .send()
            .await
            .context("network error")?;
        if let Ok(mut p) = progress.lock() {
            p.finish_upload();
        }
        let status = resp.status();
        check_status(&resp)?;
        let parsed = resp.json::<PutResponse>().await.context("bad response body")?;
        Ok((status, parsed))
    })
    .await;
    if let Ok(p) = progress.lock() {
        p.clear();
    }
    let (status, parsed) = resp?;
    if verbose {
        eprintln!(
            "[3/3] HTTP {status} · {}ms · share_key={}",
            started.elapsed().as_millis(),
            parsed.share_key
        );
    }
    Ok(parsed.share_key)
}

pub async fn put_file(
    cfg: &Config,
    key: Option<&str>,
    path: &Path,
    name_override: Option<&str>,
    ttl: Option<i64>,
    public: Option<bool>,
    verbose: bool,
) -> Result<String> {
    let file_name = match name_override {
        Some(name) => name.to_string(),
        None => path
            .file_name()
            .context("invalid file path")?
            .to_string_lossy()
            .to_string(),
    };
    let bytes = std::fs::read(path).with_context(|| format!("failed to read {}", path.display()))?;
    put_file_bytes(cfg, key, &file_name, bytes, ttl, public, verbose).await
}

pub async fn put_file_bytes(
    cfg: &Config,
    key: Option<&str>,
    file_name: &str,
    bytes: Vec<u8>,
    ttl: Option<i64>,
    public: Option<bool>,
    verbose: bool,
) -> Result<String> {
    let url = put_url(cfg, key, ttl, public);
    let file_len = bytes.len() as u64;

    if verbose {
        eprintln!(
            "[1/3] POST {url}  (kind=file, name={file_name}, size={}, ttl={}, public={})",
            human_bytes(file_len),
            ttl.map(|v| format!("{v}s")).unwrap_or_else(|| "default".to_string()),
            public.unwrap_or(true),
        );
        eprintln!("[2/3] uploading...");
    }

    // The multipart envelope is assembled by hand rather than with
    // `reqwest::multipart`, because progress needs an exact total up front and
    // needs the file bytes to flow through the counting stream. The framing is
    // a few hundred bytes, so counting the whole body keeps the bar honest --
    // it reaches 100% exactly when the last byte is out.
    const BOUNDARY: &str = "----pocketshare-boundary-7Ph3nQx2Kd";
    let head = format!(
        "--{BOUNDARY}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{}\"\r\n\
         Content-Type: application/octet-stream\r\n\r\n",
        // A quote or newline in the filename would break out of the header;
        // strip rather than reject, since the name is cosmetic here.
        file_name.replace(['"', '\r', '\n'], "")
    );
    let tail = format!("\r\n--{BOUNDARY}--\r\n");

    let mut body_bytes = Vec::with_capacity(head.len() + bytes.len() + tail.len());
    body_bytes.extend_from_slice(head.as_bytes());
    body_bytes.extend_from_slice(&bytes);
    body_bytes.extend_from_slice(tail.as_bytes());
    drop(bytes);

    let total = body_bytes.len();
    let started = Instant::now();
    let progress = Arc::new(Mutex::new(Progress::new(total as u64)));

    let resp: Result<(reqwest::StatusCode, PutResponse)> = with_retry(|| async {
        if let Ok(mut p) = progress.lock() {
            p.reset();
        }
        let body = counting_body(body_bytes.clone(), progress.clone());
        let resp = client()
            .post(&url)
            .header("X-API-Key", &cfg.api_key)
            .header(
                reqwest::header::CONTENT_TYPE,
                format!("multipart/form-data; boundary={BOUNDARY}"),
            )
            .header(reqwest::header::CONTENT_LENGTH, total)
            .body(body)
            .send()
            .await
            .context("network error")?;
        if let Ok(mut p) = progress.lock() {
            p.finish_upload();
        }
        let status = resp.status();
        check_status(&resp)?;
        let parsed = resp.json::<PutResponse>().await.context("bad response body")?;
        Ok((status, parsed))
    })
    .await;
    if let Ok(p) = progress.lock() {
        p.clear();
    }
    let (status, parsed) = resp?;
    if verbose {
        eprintln!(
            "[3/3] HTTP {status} · {}ms · share_key={}",
            started.elapsed().as_millis(),
            parsed.share_key
        );
    }
    Ok(parsed.share_key)
}

pub async fn get(cfg: &Config, key: &str, verbose: bool) -> Result<GetResult> {
    let url = format!("{}/get/{}", cfg.server_url, key);
    if verbose {
        eprintln!("[1/3] GET {url}");
    }
    let started = Instant::now();
    with_retry(|| async {
        let mut resp = client()
            .get(&url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await
            .context("network error")?;
        let ttfb_ms = started.elapsed().as_millis();
        let status = resp.status();
        check_status(&resp)?;

        let content_type = resp
            .headers()
            .get(reqwest::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("")
            .to_string();
        let content_len = resp.content_length().unwrap_or(0);
        let file_name = resp
            .headers()
            .get(reqwest::header::CONTENT_DISPOSITION)
            .and_then(|v| std::str::from_utf8(v.as_bytes()).ok())
            .and_then(extract_filename);

        if verbose {
            eprintln!(
                "[2/3] HTTP {status} · TTFB {ttfb_ms}ms · type={}{}",
                if content_type.is_empty() { "unknown" } else { &content_type },
                if content_len > 0 {
                    format!(" · size={}", human_bytes(content_len))
                } else {
                    String::new()
                }
            );
        }

        let mut progress = Progress::new(content_len);
        let mut bytes = Vec::with_capacity(content_len as usize);
        while let Some(chunk) = resp.chunk().await.context("failed reading response body")? {
            bytes.extend_from_slice(&chunk);
            progress.add(chunk.len() as u64);
        }
        progress.clear();

        if verbose {
            eprintln!(
                "[3/3] done · total {}ms · {}",
                started.elapsed().as_millis(),
                human_bytes(bytes.len() as u64)
            );
        }

        if content_type.starts_with("text/plain") {
            let text = String::from_utf8(bytes).context("response is not valid UTF-8 text")?;
            Ok(GetResult::Text(text))
        } else {
            Ok(GetResult::File {
                file_name: file_name.unwrap_or_else(|| key.to_string()),
                bytes,
            })
        }
    })
    .await
}

pub async fn list(cfg: &Config, verbose: bool) -> Result<Vec<ListItem>> {
    let url = format!("{}/list", cfg.server_url);
    if verbose {
        eprintln!("[1/2] GET {url}");
    }
    let started = Instant::now();
    let (status, items) = with_retry(|| async {
        let resp = client()
            .get(&url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await
            .context("network error")?;
        let status = resp.status();
        check_status(&resp)?;
        let items = resp.json::<Vec<ListItem>>().await.context("bad response body")?;
        Ok((status, items))
    })
    .await?;
    if verbose {
        eprintln!(
            "[2/2] HTTP {status} · {}ms · items={}",
            started.elapsed().as_millis(),
            items.len()
        );
    }
    Ok(items)
}

pub async fn create_link(cfg: &Config, key: &str, verbose: bool) -> Result<LinkResponse> {
    let url = format!("{}/link/{}", cfg.server_url, key);
    if verbose {
        eprintln!("[1/2] POST {url}");
    }
    let started = Instant::now();
    let (status, link) = with_retry(|| async {
        let resp = client()
            .post(&url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await
            .context("network error")?;
        let status = resp.status();
        check_status(&resp)?;
        let link = resp.json::<LinkResponse>().await.context("bad response body")?;
        Ok((status, link))
    })
    .await?;
    if verbose {
        eprintln!(
            "[2/2] HTTP {status} · {}ms · expires_at={}",
            started.elapsed().as_millis(),
            link.expires_at
        );
    }
    Ok(link)
}

pub async fn delete(cfg: &Config, key: &str, verbose: bool) -> Result<()> {
    let url = format!("{}/delete/{}", cfg.server_url, key);
    if verbose {
        eprintln!("[1/2] DELETE {url}");
    }
    let started = Instant::now();
    let status = with_retry(|| async {
        let resp = client()
            .delete(&url)
            .header("X-API-Key", &cfg.api_key)
            .send()
            .await
            .context("network error")?;
        let status = resp.status();
        check_status(&resp)?;
        Ok(status)
    })
    .await?;
    if verbose {
        eprintln!(
            "[2/2] HTTP {status} · {}ms",
            started.elapsed().as_millis()
        );
    }
    Ok(())
}

fn check_status(resp: &reqwest::Response) -> Result<()> {
    let status = resp.status();
    if status.is_success() {
        return Ok(());
    }
    if status.is_client_error() {
        return Err(NonRetryable(format!("server returned {status}")).into());
    }
    anyhow::bail!("server returned {status}");
}

fn percent_decode(input: &str) -> Option<String> {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            let hi = (bytes[i + 1] as char).to_digit(16)?;
            let lo = (bytes[i + 2] as char).to_digit(16)?;
            out.push(((hi << 4) | lo) as u8);
            i += 3;
        } else {
            out.push(bytes[i]);
            i += 1;
        }
    }
    String::from_utf8(out).ok()
}

fn extract_filename(disposition: &str) -> Option<String> {
    let mut fallback: Option<String> = None;
    for part in disposition.split(';').map(str::trim) {
        let lower = part.to_ascii_lowercase();
        if lower.starts_with("filename*=") {
            let val = part[10..].trim().trim_matches('"');
            let encoded = if val.len() >= 7 && val[..7].eq_ignore_ascii_case("utf-8''") {
                &val[7..]
            } else if let Some((_, rest)) = val.split_once("''") {
                rest
            } else {
                val
            };
            if let Some(decoded) = percent_decode(encoded) {
                if !decoded.is_empty() {
                    return Some(decoded);
                }
            }
        } else if lower.starts_with("filename=") {
            let val = part[9..].trim();
            let unquoted = val
                .strip_prefix('"')
                .and_then(|s| s.strip_suffix('"'))
                .unwrap_or(val);
            if !unquoted.is_empty() {
                fallback = Some(unquoted.to_string());
            }
        }
    }
    fallback
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn extract_filename_handles_ascii_utf8_and_rfc5987() {
        assert_eq!(
            extract_filename("attachment; filename=\"report.pdf\""),
            Some("report.pdf".to_string())
        );
        assert_eq!(
            extract_filename("attachment; filename=\"方寸智脑.docx\""),
            Some("方寸智脑.docx".to_string())
        );
        assert_eq!(
            extract_filename(
                "attachment; filename=\"fallback.docx\"; filename*=UTF-8''%E6%96%B9%E5%AF%B8%E6%99%BA%E8%84%91.docx"
            ),
            Some("方寸智脑.docx".to_string())
        );
    }
}
