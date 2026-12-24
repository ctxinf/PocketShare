mod client;
mod config;
mod progress;
mod retry;

use anyhow::{bail, Context, Result};
use client::GetResult;
use config::Config;
use std::io::Read;
use std::path::{Path, PathBuf};

const VERSION: &str = env!("CARGO_PKG_VERSION");

fn config_path_display() -> String {
    config::config_path()
        .map(|p| p.display().to_string())
        .unwrap_or_else(|_| "(could not determine config dir)".to_string())
}

fn usage() -> ! {
    eprintln!(
        "pshare v{VERSION}

usage:
  pshare login <api_key> [--server <url>]
  pshare put [<share_key>] [<file_path>|<text>] [--name <file_name>] [--ttl <secs>] [--private] [-v]
  pshare get <share_key> [<out_path>] [-v]
  pshare get <share_key> --link [-v]
  pshare delete <share_key> [-v]
  pshare list [-v]

config file: {}",
        config_path_display()
    );
    std::process::exit(1);
}

fn print_help() {
    println!(
        "pshare v{VERSION}

usage:
  pshare login <api_key> [--server <url>]   save server url + api_key
  pshare put [<share_key>] [<file_path>|<text>] [--name <file_name>] [--ttl <secs>] [--private] [-v]
  pshare get <share_key> [<out_path>] [-v]
  pshare get <share_key> --link [-v]        mint a temporary token download link (no api_key needed to use it)
  pshare delete <share_key> [-v]
  pshare list [-v]
  pshare -V | --version                     print version
  pshare help | -h | --help                 print this help

options:
  -n, --name <file_name>                    specify uploaded file name (for put; treats text/stdin as a file)
  -v, --verbose                             print connection steps, progress & inspect info to stderr (pipe-safe)

config file: {}",
        config_path_display()
    );
}

#[tokio::main]
async fn main() -> Result<()> {
    let mut args: Vec<String> = std::env::args().skip(1).collect();
    if args.is_empty() {
        print_help();
        return Ok(());
    }

    let verbose = take_flag(&mut args, "-v") || take_flag(&mut args, "--verbose");
    if args.is_empty() {
        print_help();
        return Ok(());
    }

    let cmd = args.remove(0);
    match cmd.as_str() {
        "login" => cmd_login(args),
        "put" => cmd_put(args, verbose).await,
        "get" => cmd_get(args, verbose).await,
        "delete" => cmd_delete(args, verbose).await,
        "list" => cmd_list(args, verbose).await,
        "-V" | "--version" | "version" => {
            println!("pshare v{VERSION}");
            Ok(())
        }
        "help" | "-h" | "--help" => {
            print_help();
            Ok(())
        }
        _ => usage(),
    }
}

fn cmd_login(mut args: Vec<String>) -> Result<()> {
    let server_url = take_flag_value(&mut args, "--server").unwrap_or_else(|| "http://127.0.0.1:3000".to_string());
    if args.len() != 1 {
        usage();
    }
    let api_key = args.remove(0);
    let cfg = Config {
        server_url: server_url.trim_end_matches('/').to_string(),
        api_key,
    };
    cfg.save()?;
    println!("logged in to {}", cfg.server_url);
    Ok(())
}

fn is_share_key(s: &str) -> bool {
    (s.len() == 3 || s.len() == 4) && s.chars().all(|c| c.is_ascii_digit())
}

fn take_flag_value(args: &mut Vec<String>, flag: &str) -> Option<String> {
    if let Some(pos) = args.iter().position(|a| a == flag) {
        args.remove(pos);
        if pos < args.len() {
            return Some(args.remove(pos));
        }
    }
    None
}

fn take_flag(args: &mut Vec<String>, flag: &str) -> bool {
    if let Some(pos) = args.iter().position(|a| a == flag) {
        args.remove(pos);
        true
    } else {
        false
    }
}

fn take_flag_value_strict(args: &mut Vec<String>, flags: &[&str]) -> Result<Option<String>> {
    if let Some(pos) = args.iter().position(|a| flags.iter().any(|f| a == f)) {
        let flag = args.remove(pos);
        if pos >= args.len() {
            bail!("{flag} requires a value");
        }
        return Ok(Some(args.remove(pos)));
    }
    Ok(None)
}

fn validate_file_name(name: &str) -> Result<()> {
    if name.is_empty() {
        bail!("--name must not be empty");
    }
    if name == "."
        || name == ".."
        || name.contains('/')
        || name.contains('\\')
        || name.contains('\0')
    {
        bail!("--name must be a plain file name without path separators");
    }
    if name.chars().any(|c| c == '\r' || c == '\n' || c == '"') {
        bail!("--name must not contain quotes or line breaks");
    }
    Ok(())
}

async fn cmd_put(mut args: Vec<String>, verbose: bool) -> Result<()> {
    let cfg = Config::load()?;
    let file_name = take_flag_value_strict(&mut args, &["--name", "-n"])?;
    if let Some(ref name) = file_name {
        validate_file_name(name)?;
    }
    let ttl: Option<i64> = take_flag_value(&mut args, "--ttl")
        .map(|v| v.parse().context("--ttl must be a number of seconds"))
        .transpose()?;
    let private = take_flag(&mut args, "--private");
    let public = if private { Some(false) } else { None };

    let (key, content_arg): (Option<String>, Option<String>) = match args.len() {
        0 => (None, None),
        1 => {
            if is_share_key(&args[0]) {
                (Some(args.remove(0)), None)
            } else {
                (None, Some(args.remove(0)))
            }
        }
        2 => (Some(args.remove(0)), Some(args.remove(0))),
        _ => usage(),
    };

    let share_key = match content_arg {
        Some(content) if Path::new(&content).is_file() => {
            client::put_file(
                &cfg,
                key.as_deref(),
                Path::new(&content),
                file_name.as_deref(),
                ttl,
                public,
                verbose,
            )
            .await?
        }
        Some(text) => {
            if let Some(name) = file_name {
                client::put_file_bytes(
                    &cfg,
                    key.as_deref(),
                    &name,
                    text.into_bytes(),
                    ttl,
                    public,
                    verbose,
                )
                .await?
            } else {
                client::put_content(&cfg, key.as_deref(), text.as_bytes(), ttl, public, verbose)
                    .await?
            }
        }
        None => {
            let mut buf = Vec::new();
            std::io::stdin()
                .read_to_end(&mut buf)
                .context("failed reading stdin")?;
            if buf.is_empty() {
                bail!("no content provided: pass a file path, text, or pipe data via stdin");
            }
            if let Some(name) = file_name {
                client::put_file_bytes(&cfg, key.as_deref(), &name, buf, ttl, public, verbose)
                    .await?
            } else {
                client::put_content(&cfg, key.as_deref(), &buf, ttl, public, verbose).await?
            }
        }
    };

    println!("{share_key}");
    Ok(())
}

async fn cmd_get(mut args: Vec<String>, verbose: bool) -> Result<()> {
    let cfg = Config::load()?;
    let want_link = take_flag(&mut args, "--link");
    if args.is_empty() || args.len() > 2 {
        usage();
    }
    let key = args.remove(0);

    if want_link {
        if !args.is_empty() {
            usage();
        }
        let link = client::create_link(&cfg, &key, verbose).await?;
        println!("{}/dl/{}?token={}", cfg.server_url, key, link.token);
        println!("expires_at={} (auto-renews on access)", link.expires_at);
        return Ok(());
    }

    let out_arg = if args.is_empty() { None } else { Some(args.remove(0)) };

    match client::get(&cfg, &key, verbose).await? {
        GetResult::Text(text) => {
            if let Some(out) = out_arg {
                let out_path = resolve_out_path(&out, "share.txt");
                std::fs::write(&out_path, &text)?;
                if verbose {
                    eprintln!("[pshare] saved text to {}", out_path.display());
                }
                println!("saved to {}", out_path.display());
            } else {
                print!("{text}");
            }
        }
        GetResult::File { file_name, bytes } => {
            let out_path = match out_arg {
                Some(out) => resolve_out_path(&out, &file_name),
                None => PathBuf::from(&file_name),
            };
            if let Some(parent) = out_path.parent() {
                if !parent.as_os_str().is_empty() {
                    std::fs::create_dir_all(parent)?;
                }
            }
            std::fs::write(&out_path, &bytes)?;
            if verbose {
                eprintln!("[pshare] saved file to {}", out_path.display());
            }
            println!("saved to {}", out_path.display());
        }
    }
    Ok(())
}

async fn cmd_delete(args: Vec<String>, verbose: bool) -> Result<()> {
    if args.len() != 1 {
        usage();
    }
    let cfg = Config::load()?;
    client::delete(&cfg, &args[0], verbose).await?;
    println!("deleted {}", args[0]);
    Ok(())
}

fn resolve_out_path(out: &str, default_file_name: &str) -> PathBuf {
    let p = PathBuf::from(out);
    if out.ends_with('/') || p.is_dir() {
        p.join(default_file_name)
    } else {
        p
    }
}

async fn cmd_list(args: Vec<String>, verbose: bool) -> Result<()> {
    if !args.is_empty() {
        usage();
    }
    let cfg = Config::load()?;
    let items = client::list(&cfg, verbose).await?;
    if items.is_empty() {
        println!("(no public shares)");
        return Ok(());
    }
    for item in items {
        let name = item.raw_file_name.unwrap_or_else(|| "-".to_string());
        println!(
            "{}\t{}\t{}\tcreated_at={}\texpires_at={}",
            item.share_key, item.kind, name, item.created_at, item.expires_at
        );
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn take_flag_value_strict_parses_long_and_short() {
        let mut args = vec!["foo.bin".into(), "--name".into(), "bar.bin".into()];
        assert_eq!(
            take_flag_value_strict(&mut args, &["--name", "-n"]).unwrap(),
            Some("bar.bin".to_string())
        );
        assert_eq!(args, vec!["foo.bin"]);

        let mut args = vec!["-n".into(), "baz.txt".into(), "hello".into()];
        assert_eq!(
            take_flag_value_strict(&mut args, &["--name", "-n"]).unwrap(),
            Some("baz.txt".to_string())
        );
        assert_eq!(args, vec!["hello"]);
    }

    #[test]
    fn take_flag_value_strict_errors_when_missing_value() {
        let mut args = vec!["foo.bin".into(), "--name".into()];
        assert!(take_flag_value_strict(&mut args, &["--name", "-n"]).is_err());
    }

    #[test]
    fn validate_file_name_accepts_plain_names_and_rejects_unsafe() {
        assert!(validate_file_name("report.pdf").is_ok());
        assert!(validate_file_name("backup-2026.tar.gz").is_ok());
        assert!(validate_file_name("").is_err());
        assert!(validate_file_name(".").is_err());
        assert!(validate_file_name("..").is_err());
        assert!(validate_file_name("a/b.txt").is_err());
        assert!(validate_file_name("a\\b.txt").is_err());
        assert!(validate_file_name("bad\"name.txt").is_err());
        assert!(validate_file_name("bad\nname.txt").is_err());
    }
}
