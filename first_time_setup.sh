#!/usr/bin/env bash
set -euo pipefail

JUST_VERSION="1.58.0"
PINNED_NDK_VERSION="28.2.13676358"
ROOT_DIR="$(cd -P -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
BIN_DIR=""
SKIP_SHELL_PROFILE="false"
BIN_ON_PATH="false"
PERSIST_BIN="false"
PATH_PERSISTED="false"
ORIGINAL_PATH="$PATH"
SDK_SOURCE=""

usage() {
  cat <<EOF
Usage: ./first_time_setup.sh [--bin-dir PATH] [--skip-shell-profile] [--help]

Installs Just and the pinned Android SDK parts when they are missing, then
runs just setup. Safe to run again.

Options:
  --bin-dir PATH          directory to install Just into, default ~/.local/bin
  --skip-shell-profile    do not append anything to ~/.zshrc or ~/.bashrc
  --help                  show this help and exit
EOF
}

fail() {
  printf 'Setup failed: %s\n' "$*" >&2
  exit 1
}

usage_error() {
  printf 'first_time_setup.sh: %s\n\n' "$*" >&2
  usage >&2
  exit 2
}

info() {
  printf '%s\n' "$*"
}

has_command() {
  command -v "$1" >/dev/null 2>&1
}

require_command() {
  has_command "$1" || fail "Required command '$1' is missing."
}

version_at_least() {
  [[ "$(printf '%s\n%s\n' "$2" "$1" | sort -V | head -n1)" == "$2" ]]
}

in_container() {
  [[ -e /run/.containerenv || -n "${CONTAINER_ID:-}" ]]
}

path_contains() {
  case ":$PATH:" in
    *":$1:"*) return 0 ;;
    *) return 1 ;;
  esac
}

parse_options() {
  while (($# > 0)); do
    case "$1" in
      --bin-dir)
        (($# >= 2)) || usage_error "--bin-dir needs a PATH."
        [[ -n "$2" ]] || usage_error "--bin-dir needs a non empty PATH."
        BIN_DIR="$2"
        shift 2
        ;;
      --skip-shell-profile)
        SKIP_SHELL_PROFILE="true"
        shift
        ;;
      -h|--help)
        usage
        exit 0
        ;;
      *)
        usage_error "Unknown option: $1"
        ;;
    esac
  done
}

ensure_writable_directory() {
  local directory="$1"
  local probe
  mkdir -p "$directory" || fail "Cannot create $directory."
  probe="$directory/.mj-pdf-write-test-$$"
  (umask 077 && : >"$probe") || fail "$directory is not writable."
  rm -f "$probe"
}

detect_host() {
  local kernel
  kernel="$(uname -s)"
  MACHINE="$(uname -m)"
  case "$kernel" in
    Darwin) HOST_OS="macos" ;;
    Linux) HOST_OS="linux" ;;
    MINGW*|MSYS*|CYGWIN*) HOST_OS="windows" ;;
    *) fail "Unsupported operating system kernel: $kernel" ;;
  esac
}

select_just_asset() {
  local target
  ARCHIVE_EXTENSION="tar.gz"
  case "$HOST_OS:$MACHINE" in
    linux:x86_64|linux:amd64)
      target="x86_64-unknown-linux-musl"
      JUST_SHA256="4a5cc2f53e6f0f8c59092a6cc38291eb729d46a7dd95d3ae582008881b84931d"
      ;;
    linux:aarch64|linux:arm64)
      target="aarch64-unknown-linux-musl"
      JUST_SHA256="748237128c4c40cbdabc65e841d05ceba13cc23a91eaba395495894c1d9764df"
      ;;
    macos:x86_64|macos:amd64)
      target="x86_64-apple-darwin"
      JUST_SHA256="9a09cfef66aaa79da58203970103a0684307716caaabd3e9844cacc4dc0f4023"
      ;;
    macos:arm64|macos:aarch64)
      target="aarch64-apple-darwin"
      JUST_SHA256="50ae3e996c974a0bf32ea7d10f495070df33f1b43e0616b2769e3d4821ed8f48"
      ;;
    windows:x86_64|windows:amd64)
      target="x86_64-pc-windows-msvc"
      ARCHIVE_EXTENSION="zip"
      JUST_SHA256="759f16fb7aa17c5c8b9594b6d4a8c1a6630dfd042cf2b3ff84841454d3d188dc"
      ;;
    windows:arm64|windows:aarch64)
      target="aarch64-pc-windows-msvc"
      ARCHIVE_EXTENSION="zip"
      JUST_SHA256="3a39ed629eb67678976c811a4da46f7985a2c22f4dbabe017b8b2eb5ceb5d01c"
      ;;
    *) fail "Unsupported platform and architecture: $HOST_OS $MACHINE" ;;
  esac
  JUST_ARCHIVE="just-$JUST_VERSION-$target.$ARCHIVE_EXTENSION"
  JUST_URL="https://github.com/casey/just/releases/download/$JUST_VERSION/$JUST_ARCHIVE"
}

select_downloader() {
  if has_command curl; then
    DOWNLOADER="curl"
  elif has_command wget; then
    DOWNLOADER="wget"
  else
    fail "Either curl or wget is required to download Just."
  fi
}

download_to() {
  local url="$1"
  local destination="$2"
  if [[ "$DOWNLOADER" == "curl" ]]; then
    curl -fsSL --retry 3 --connect-timeout 10 --max-time 600 -o "$destination" "$url"
  else
    wget --timeout=30 --tries=3 -q -O "$destination" "$url"
  fi
}

sha256_file() {
  local output
  if has_command sha256sum; then
    output="$(sha256sum "$1")"
  elif has_command shasum; then
    output="$(shasum -a 256 "$1")"
  elif has_command openssl; then
    output="$(openssl dgst -sha256 "$1")"
    printf '%s\n' "${output##* }"
    return
  else
    fail "A SHA-256 tool is required: sha256sum, shasum, or openssl."
  fi
  printf '%s\n' "${output%% *}"
}

installed_just_version() {
  local output
  output="$(just --version 2>/dev/null || true)"
  printf '%s\n' "${output#just }"
}

install_just() {
  local archive="$TEMP_DIR/$JUST_ARCHIVE"
  local extracted="$TEMP_DIR/just"
  local source_binary="$extracted/just"
  local destination="$BIN_DIR/just"
  local have
  local actual

  have="$(installed_just_version)"
  if has_command just && version_at_least "$have" "$JUST_VERSION"; then
    info "Just $have is already available."
    if [[ "$(command -v just)" == "$BIN_DIR/just" ]]; then
      PERSIST_BIN="true"
    fi
    return
  fi

  info "Installing Just $JUST_VERSION into $BIN_DIR."
  download_to "$JUST_URL" "$archive" || fail "Cannot download $JUST_URL."
  actual="$(sha256_file "$archive")"
  [[ "$actual" == "$JUST_SHA256" ]] || fail "Checksum verification failed for $JUST_ARCHIVE."
  mkdir -p "$extracted"
  if [[ "$ARCHIVE_EXTENSION" == "zip" ]]; then
    require_command unzip
    unzip -q "$archive" -d "$extracted"
    source_binary="$source_binary.exe"
    destination="$destination.exe"
  else
    require_command tar
    tar -xzf "$archive" -C "$extracted"
  fi
  [[ -f "$source_binary" ]] || fail "The Just archive did not contain the expected binary."
  cp "$source_binary" "$destination.tmp"
  chmod +x "$destination.tmp"
  mv "$destination.tmp" "$destination"
  hash -r
  PERSIST_BIN="true"
}

java_command() {
  if [[ -n "${JAVA_HOME:-}" ]]; then
    printf '%s\n' "$JAVA_HOME/bin/java"
  else
    printf '%s\n' "java"
  fi
}

require_java_17_or_newer() {
  local java
  local output
  local major
  java="$(java_command)"
  if [[ "$java" == "java" ]]; then
    require_command java
  else
    [[ -x "$java" ]] || fail "JAVA_HOME is $JAVA_HOME but $java does not exist."
  fi
  output="$("$java" -version 2>&1)" || fail "Java could not start: $java"
  [[ "$output" =~ version\ \"([0-9]+)(\.([0-9]+))? ]] || fail "Cannot read the Java version from: ${output%%$'\n'*}"
  major="${BASH_REMATCH[1]}"
  if [[ "$major" == "1" ]]; then
    major="${BASH_REMATCH[3]:-0}"
  fi
  ((major >= 17)) || fail "Java 17 or newer is required. Found: ${output%%$'\n'*}"
  info "Java $major is available at $java."
}

local_properties_sdk_dir() {
  local file="$ROOT_DIR/local.properties"
  local line
  local value=""
  [[ -f "$file" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    if [[ "$line" =~ ^[[:space:]]*sdk\.dir[[:space:]]*[=:][[:space:]]*(.*)$ ]]; then
      value="${BASH_REMATCH[1]}"
    fi
  done <"$file"
  if [[ -n "$value" && "$value" != /* ]]; then
    value="$ROOT_DIR/$value"
  fi
  printf '%s' "$value"
}

use_sdk() {
  SDK_DIR="$1"
  SDK_SOURCE="$2"
  info "Android SDK: $SDK_DIR, from $SDK_SOURCE"
}

find_android_sdk() {
  local candidate
  local variable
  candidate="$(local_properties_sdk_dir)"
  if [[ -n "$candidate" ]]; then
    if [[ -d "$candidate" ]]; then
      use_sdk "$candidate" "sdk.dir in local.properties"
      return
    fi
    info "Note: sdk.dir in local.properties names $candidate, which does not exist, so it is skipped."
  fi
  for variable in ANDROID_HOME ANDROID_SDK_ROOT; do
    candidate="${!variable:-}"
    if [[ -n "$candidate" ]]; then
      [[ -d "$candidate" ]] || fail "$variable is $candidate, which does not exist."
      use_sdk "$candidate" "$variable"
      return
    fi
  done
  for candidate in "/opt/android-sdk" "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do
    if [[ -d "$candidate" ]]; then
      use_sdk "$candidate" "the directory search"
      return
    fi
  done
  fail "Install Android command-line tools, then set ANDROID_HOME."
}

find_sdkmanager() {
  local candidate
  for candidate in \
    "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" \
    "$SDK_DIR/cmdline-tools/bin/sdkmanager" \
    "$SDK_DIR/tools/bin/sdkmanager"; do
    if [[ -x "$candidate" ]]; then
      SDKMANAGER="$candidate"
      return
    fi
  done
  for candidate in "$SDK_DIR"/cmdline-tools/*/bin/sdkmanager; do
    if [[ -x "$candidate" ]]; then
      SDKMANAGER="$candidate"
      return
    fi
  done
  SDKMANAGER=""
}

ensure_android_packages() {
  local packages=(
    "platform-tools"
    "platforms;android-36"
    "build-tools;36.0.0"
    "ndk;$PINNED_NDK_VERSION"
    "cmake;3.22.1"
  )
  local paths=(
    "$SDK_DIR/platform-tools/adb"
    "$SDK_DIR/platforms/android-36"
    "$SDK_DIR/build-tools/36.0.0"
    "$SDK_DIR/ndk/$PINNED_NDK_VERSION"
    "$SDK_DIR/cmake/3.22.1"
  )
  local missing=()
  local index

  for index in "${!packages[@]}"; do
    if [[ ! -e "${paths[$index]}" ]]; then
      missing+=("${packages[$index]}")
    fi
  done
  if ((${#missing[@]} == 0)); then
    info "Pinned Android SDK parts are already installed."
    return
  fi

  find_sdkmanager
  [[ -n "$SDKMANAGER" ]] || fail "Missing SDK packages and no sdkmanager was found under $SDK_DIR/cmdline-tools."
  info "Installing missing Android SDK parts: ${missing[*]}"
  "$SDKMANAGER" --sdk_root="$SDK_DIR" "${missing[@]}" || fail "sdkmanager failed. Check network access and Android license acceptance."

  for index in "${!packages[@]}"; do
    [[ -e "${paths[$index]}" ]] || fail "sdkmanager did not install ${packages[$index]}."
  done
}

ensure_local_properties() {
  local file="$ROOT_DIR/local.properties"
  local existing
  if [[ -e "$file" ]]; then
    existing="$(local_properties_sdk_dir)"
    if [[ -z "$existing" ]]; then
      info "local.properties exists without sdk.dir, left unchanged."
    elif [[ "$existing" == "$SDK_DIR" ]]; then
      info "local.properties exists and points sdk.dir to $existing, left unchanged."
    elif [[ ! -d "$existing" && "$SDK_SOURCE" == "the directory search" ]]; then
      fail "local.properties points sdk.dir to $existing, which does not exist, so Gradle cannot find the SDK. Set sdk.dir=$SDK_DIR in $file or delete the file, then run this script again."
    else
      info "local.properties exists and points sdk.dir to $existing, not $SDK_DIR, left unchanged."
    fi
    return
  fi
  if [[ "$SDK_SOURCE" != "the directory search" ]]; then
    info "local.properties not created: Gradle finds the SDK through $SDK_SOURCE."
    return
  fi
  printf 'sdk.dir=%s\n' "$SDK_DIR" >"$file" || fail "Cannot write $file."
  info "Created local.properties with sdk.dir=$SDK_DIR."
}

persist_line() {
  local profile="$1"
  local entry="$2"
  local line
  if [[ -f "$profile" ]]; then
    while IFS= read -r line || [[ -n "$line" ]]; do
      [[ "$line" == "$entry" ]] && return
    done <"$profile"
  fi
  printf '\n%s\n' "$entry" >>"$profile" || fail "Cannot update $profile."
  info "Added to $profile: $entry"
}

persist_environment() {
  local profile
  if [[ "$SKIP_SHELL_PROFILE" == "true" ]]; then
    info "Skipping the shell profile, as --skip-shell-profile asks."
    return
  fi
  if in_container; then
    info "Skipping the shell profile: this is a container that shares the host home directory, so its paths would break host shells."
    return
  fi
  case "${SHELL:-}" in
    */zsh) profile="$HOME/.zshrc" ;;
    *) profile="$HOME/.bashrc" ;;
  esac
  if [[ "$PERSIST_BIN" == "true" && "$BIN_ON_PATH" == "false" ]]; then
    persist_line "$profile" "export PATH=\"$BIN_DIR:\$PATH\""
    PATH_PERSISTED="true"
  fi
  if [[ "$SDK_SOURCE" == "ANDROID_HOME" || "$SDK_SOURCE" == "ANDROID_SDK_ROOT" ]]; then
    info "Not adding the SDK variables to $profile: $SDK_SOURCE already gives the SDK."
    return
  fi
  persist_line "$profile" "export ANDROID_SDK_ROOT=\"$SDK_DIR\""
  persist_line "$profile" "export ANDROID_HOME=\"$SDK_DIR\""
}

first_just_on_original_path() {
  local directories
  local directory
  IFS=: read -r -a directories <<<"$ORIGINAL_PATH"
  for directory in "${directories[@]}"; do
    if [[ -n "$directory" && -f "$directory/just" && -x "$directory/just" ]]; then
      printf '%s\n' "$directory/just"
      return
    fi
  done
}

report_shell_just() {
  local first
  local first_directory
  local version
  [[ "$PERSIST_BIN" == "true" && "$PATH_PERSISTED" == "false" ]] || return 0
  first="$(first_just_on_original_path)"
  [[ -n "$first" ]] || return 0
  first_directory="$(cd -P -- "${first%/*}" 2>/dev/null && pwd)" || return 0
  [[ "$first_directory" != "$BIN_DIR" ]] || return 0
  version="$("$first" --version 2>/dev/null || true)"
  version="${version#just }"
  version_at_least "$version" "$JUST_VERSION" && return 0
  info "Note: your shell runs Just ${version:-of unknown version} from $first, which is older than $JUST_VERSION. Put $BIN_DIR before ${first%/*} on PATH, or remove $first."
}

main() {
  parse_options "$@"
  [[ -n "${HOME:-}" ]] || fail "HOME is not set."
  [[ -n "$BIN_DIR" ]] || BIN_DIR="$HOME/.local/bin"
  require_command uname
  require_command mkdir
  require_command mktemp
  require_command cp
  require_command chmod
  require_command mv
  require_command rm
  require_command sort
  require_command git
  require_command python3

  detect_host
  select_just_asset
  select_downloader
  ensure_writable_directory "$BIN_DIR"
  BIN_DIR="$(cd -P -- "$BIN_DIR" && pwd)"
  if path_contains "$BIN_DIR"; then
    BIN_ON_PATH="true"
  fi
  export PATH="$BIN_DIR:$PATH"

  TEMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/mj-pdf-setup.XXXXXX")" || fail "Cannot create a temporary directory."
  trap 'rm -rf "$TEMP_DIR"' EXIT

  install_just
  version_at_least "$(installed_just_version)" "$JUST_VERSION" || fail "Just version verification failed."
  require_java_17_or_newer
  find_android_sdk
  export ANDROID_SDK_ROOT="$SDK_DIR"
  export ANDROID_HOME="$SDK_DIR"
  ensure_android_packages
  ensure_local_properties
  persist_environment
  report_shell_just

  info "Running project setup."
  (cd "$ROOT_DIR" && just setup)
  info "MJ PDF Reader is ready. Run just from the repository root to list the recipes."
}

main "$@"
