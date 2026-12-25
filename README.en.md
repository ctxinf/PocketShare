<h1 align="center"><img src="web/icon.svg" width="26" height="26" alt=""> PocketShare</h1>
<p align="center"><a href="README.md">中文</a> · English</p>

<p align="center">A self-hosted tool for personal use. Share text and files across devices.</p>

![PocketShare overview: settings, sharing, share codes, and terminal retrieval](docs/screenshots/overview-full.png)

- Plain HTTP with a simple C/S architecture, straightforward interactions and broad compatibility.
- Multi-device: Web, CLI, Android (share in / share out)
- Other details: no user management, API Key authentication only, low resource usage (server 5.1 MB, RSS 7 MiB), SQLite for data, filesystem storage for files, automatic cleanup and expiration.


## Contents

- [1. Installation](#1-installation)
  - [1. Server installation (option 1: Docker)](#1-docker)
  - [2. Server installation (option 2: Binaries/systemd)](#2-binariessystemd)
    - [2.1 Install with a script](#21-install-with-a-script)
    - [2.2 Download directly](#22-download-directly)
    - [2.3 Local installation](#23-local-installation)
  - [3. CLI installation](#3-cli-installation)
  - [4. Android installation](#4-android-installation)
- [2. Usage](#2-usage)
- [3. Comparison](#3-comparison)

## 1. Installation

<details id="1-docker">
<summary>1. Server installation (option 1: Docker)</summary>

Save the following as `config.toml` next to `compose.yml` and edit it as needed:

```toml
listen_addr = "0.0.0.0:3000"
data_dir = "/data"
path_prefix = ""
max_file_bytes = 104857600
default_ttl_secs = 3600
cleanup_interval_secs = 60
```

Inside the container, listen on `0.0.0.0`; keep `data_dir = "/data"` to use the persistent volume. The upload limit is in bytes; TTL and cleanup interval are in seconds. `path_prefix` sets a URL prefix (empty means the root path).

Save as `compose.yml`:

```yaml
services:
  pocketshare:
    image: ghcr.io/ctxinf/pocketshare:latest
    ports:
      - "127.0.0.1:3000:3000"
    volumes:
      - ./config.toml:/etc/PocketShare/config.toml:ro
      - pocketshare-data:/data
    restart: unless-stopped
volumes:
  pocketshare-data:
```

```sh
docker compose up -d
docker compose exec pocketshare cat /data/api_key
```

Open `http://localhost:3000` and enter the API Key. Data persists in the volume. For internet access, place an HTTPS reverse proxy in front of `127.0.0.1:3000`. Installing the PWA requires HTTPS or localhost.

The host configuration is mounted read-only at `/etc/PocketShare/config.toml`. Create the file before starting the container. After edits, run `docker compose restart pocketshare`. If you change `path_prefix` or the internal port, also update the health check; port changes require updating the port mapping.

</details>

<details id="2-binariessystemd">
<summary>2. Server installation (option 2: Binaries/systemd)</summary>

The server binary is `pocket-share-server`; the CLI uses the shorter name `pshare` for convenient typing.

The default server configuration on Linux/macOS is `~/.config/PocketShare/config.toml` (`$XDG_CONFIG_HOME` overrides `~/.config`). On Windows it is `%APPDATA%/PocketShare/config.toml`. Start once to generate it, or pass `pocket-share-server --config /path/to/config.toml`:

```toml
listen_addr = "127.0.0.1:3000"
data_dir = "/home/<user>/.local/share/PocketShare"
path_prefix = ""
max_file_bytes = 104857600
default_ttl_secs = 3600
cleanup_interval_secs = 60
```

Replace `<user>` with your username and use an absolute path; TOML does not expand `~`. The generated file already contains the correct data path. Restart the server after editing. CLI configuration is stored under the system configuration directory as `PocketShare/config.json`.

Existing installations need no migration: the server keeps using a config file in the old location (its `data_dir` is unchanged), and the CLI migrates an old `pshare/config.json` to `PocketShare/config.json` automatically.

<details id="21-install-with-a-script">
<summary>2.1 Install with a script</summary>

Linux / macOS; installs the server to `~/.local/bin`, without Rust:

```sh
curl -fsSL https://raw.githubusercontent.com/ctxinf/PocketShare/main/deploy/install-server.sh | sh
export PATH="$HOME/.local/bin:$PATH"
pocket-share-server
```

On Linux, stop the foreground server and install the systemd user service:

```sh
bash ~/.local/bin/PocketShare-systemd/deploy.sh
```

To pin a version, download the script and run `VERSION=v0.2.0 sh install-server.sh`.

</details>

<details id="22-download-directly">
<summary>2.2 Download directly</summary>

On Linux, download the latest release (x86_64 / arm64 auto-detected) and install to `~/.local/bin`:

```sh
case "$(uname -m)" in
  x86_64) target=x86_64-unknown-linux-gnu ;;
  aarch64|arm64) target=aarch64-unknown-linux-gnu ;;
esac
wget "https://github.com/ctxinf/PocketShare/releases/latest/download/PocketShare-$target.tar.gz"
tar xzf "PocketShare-$target.tar.gz"
mkdir -p ~/.local/bin
install -m 755 bin/pocket-share-server bin/pshare ~/.local/bin/
export PATH="$HOME/.local/bin:$PATH"
pocket-share-server
```

For a systemd user service, run `bash deploy.sh` after extracting. On other systems, download your OS/architecture from [Releases](https://github.com/ctxinf/PocketShare/releases/latest), extract, and run `bin/pocket-share-server` (`.exe` on Windows). The CLI is `bin/pshare`.

The first run creates configuration and an API Key; startup logs show their locations. Restart after changing configuration. See the [deployment guide](deploy/systemd/package-usage.md) for systemd details.

</details>

<details id="23-local-installation">
<summary>2.3 Local installation</summary>

Install the Rust toolchain and C/C++ build tools, then build the server from source:

```sh
git clone https://github.com/ctxinf/PocketShare.git
cd PocketShare
cargo build --release --locked --manifest-path server/Cargo.toml
mkdir -p ~/.local/bin
install -m 755 server/target/release/pocket-share-server ~/.local/bin/
export PATH="$HOME/.local/bin:$PATH"
pocket-share-server
```

</details>

</details>

<details id="3-cli-installation">
<summary>3. CLI installation</summary>

Install `pshare` separately on Linux / macOS, without the server or Rust. With Homebrew:

```sh
brew install ctxinf/tap/pshare
```

Or with the install script (run it again to update to the latest release):

```sh
curl -fsSL https://raw.githubusercontent.com/ctxinf/PocketShare/main/deploy/install-cli.sh | sh
export PATH="$HOME/.local/bin:$PATH"
pshare login <API_KEY> --server https://share.example.com
```

Alternatively, download `bin/pshare` (`bin/pshare.exe` on Windows) from [Releases](https://github.com/ctxinf/PocketShare/releases/latest), or build from the repository root:

```sh
cargo build --release --locked --manifest-path cli/Cargo.toml
install -m 755 cli/target/release/pshare ~/.local/bin/
```

</details>

<details id="4-android-installation">
<summary>4. Android installation</summary>

Download the APK from [Releases](https://github.com/ctxinf/PocketShare/releases/latest), install it, and enter your server address and API Key. Use "Share → PocketShare" in other apps to upload; the Receive tab fetches by share code, lists shares, and forwards content to other apps.

![Android client: share and receive](docs/screenshots/06-android.png)

</details>

## 2. Usage

<details>
<summary>1. Open Settings and enter the API Key</summary>

The server address defaults to the current page address. Use the same server and API Key on each device.

![1. Open Settings and enter the API Key](docs/screenshots/01-settings.png)

</details>

<details>
<summary>2. Enter text or select a file, then share</summary>

Copy the share code. Set an expiry in advanced options.

![2. Enter text or select a file, then share](docs/screenshots/02-share.png)

</details>

<details>
<summary>3. Enter the code on another device</summary>

Copy the text or download the file.

![3. Enter the code on another device](docs/screenshots/03-receive.png)

</details>

<details>
<summary>4. View, receive or delete shares from the list</summary>

Private shares are accessible by code and hidden from the list.

![4. View, receive or delete shares from the list](docs/screenshots/04-list.png)

</details>

<details>
<summary>5. Share and receive from the terminal</summary>

![List shares and retrieve a file from the terminal](docs/screenshots/05-cli.png)

```bash
pshare login <API_KEY> --server https://share.example.com
pshare put 'hello'
pshare put ./photo.png
pshare put ./photo.png --name avatar.png
cat notes.txt | pshare put --name notes.txt
pshare get <CODE>
pshare get <CODE> --link
pshare list
pshare delete <CODE>
```

</details>

## 3. Comparison

| Alternative | Approach | PocketShare |
| --- | --- | --- |
| WeChat File Transfer | Cloud service | Self-hosted alternative |
| [LocalSend](https://localsend.org/) | LAN sharing, device discovery | HTTP server over the internet |
| [PocketChest](https://github.com/Hzao/PocketChest) | Serverless | Runs on your own machine |
