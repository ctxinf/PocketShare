#!/usr/bin/env python3
"""Generate the Homebrew formula for the pshare CLI.

Usage: update-homebrew-formula.py <version> <artifacts-dir> <output.rb>
Reads PocketShare-<target>.tar.gz.sha256 files from the artifacts dir
(the files the release workflow uploads next to each archive).
"""
import pathlib
import sys

TARGETS = {
    ("macos", "arm"): "aarch64-apple-darwin",
    ("macos", "intel"): "x86_64-apple-darwin",
    ("linux", "arm"): "aarch64-unknown-linux-gnu",
    ("linux", "intel"): "x86_64-unknown-linux-gnu",
}

def sha256_of(artifacts: pathlib.Path, target: str) -> str:
    name = f"PocketShare-{target}.tar.gz.sha256"
    text = (artifacts / name).read_text().split()
    if not text or len(text[0]) != 64:
        raise SystemExit(f"bad checksum file: {name}")
    return text[0]

def main() -> None:
    version, artifacts, output = sys.argv[1].lstrip("v"), pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3])
    blocks = []
    for os_name in ("macos", "linux"):
        lines = [f"  on_{os_name} do"]
        for cpu in ("arm", "intel"):
            target = TARGETS[(os_name, cpu)]
            lines += [
                f"    on_{cpu} do",
                f'      url "https://github.com/ctxinf/PocketShare/releases/download/v{version}/PocketShare-{target}.tar.gz"',
                f'      sha256 "{sha256_of(artifacts, target)}"',
                "    end",
            ]
        lines.append("  end")
        blocks.append("\n".join(lines))
    output.write_text(f'''class Pshare < Formula
  desc "PocketShare CLI: share text and files from the terminal"
  homepage "https://github.com/ctxinf/PocketShare"
  version "{version}"

{chr(10).join(blocks)}

  def install
    bin.install "bin/pshare"
  end

  test do
    assert_match "pshare v#{{version}}", shell_output("#{{bin}}/pshare --version")
  end
end
''')
    print(f"wrote {output} for v{version}")

if __name__ == "__main__":
    main()
