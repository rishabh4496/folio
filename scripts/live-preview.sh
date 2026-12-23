#!/usr/bin/env bash
set -Eeuo pipefail

usage() {
    echo "Usage: $0 [--device SERIAL | --tcpip HOST:PORT | --avd NAME]" >&2
    echo "Set FOLIO_DEVICE_SERIAL to choose an existing adb target by default." >&2
}

target_mode=""
target_value=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --device|--tcpip|--avd)
            if [[ $# -lt 2 || -z "$2" || -n "$target_mode" ]]; then
                usage
                exit 2
            fi
            target_mode="${1#--}"
            target_value="$2"
            shift 2
            ;;
        *)
            usage
            exit 2
            ;;
    esac
done

if [[ -z "$target_mode" && -n "${FOLIO_DEVICE_SERIAL:-}" ]]; then
    target_mode="device"
    target_value="$FOLIO_DEVICE_SERIAL"
fi

if ! command -v adb >/dev/null 2>&1; then
    echo "adb is required. Install Android SDK Platform Tools and add adb to PATH." >&2
    exit 1
fi

get_device_state() {
    adb devices | awk -v wanted="$1" '$1 == wanted { print $2; exit }'
}

get_ready_devices() {
    adb devices | awk '$2 == "device" { print $1 }'
}

get_avd_name() {
    local output
    output="$(adb -s "$1" emu avd name 2>/dev/null || true)"
    printf '%s\n' "$output" | sed -n '1p' | tr -d '\r'
}

find_running_avd() {
    local serial avd_name
    while read -r serial; do
        [[ "$serial" == emulator-* ]] || continue
        avd_name="$(get_avd_name "$serial")"
        if [[ "$avd_name" == "$1" ]]; then
            printf '%s\n' "$serial"
            return 0
        fi
    done < <(get_ready_devices)
    return 1
}

resolve_emulator_command() {
    if command -v emulator >/dev/null 2>&1; then
        command -v emulator
        return 0
    fi
    local sdk_root candidate
    for sdk_root in "${ANDROID_SDK_ROOT:-}" "${ANDROID_HOME:-}"; do
        [[ -n "$sdk_root" ]] || continue
        candidate="$sdk_root/emulator/emulator"
        if [[ -x "$candidate" ]]; then
            printf '%s\n' "$candidate"
            return 0
        fi
    done
    return 1
}

wait_for_target() {
    local serial="$1"
    local state boot_completed attempt
    echo "Waiting for $serial to finish booting…"
    for ((attempt = 0; attempt < 180; attempt++)); do
        state="$(get_device_state "$serial")"
        if [[ "$state" == unauthorized ]]; then
            echo "Target '$serial' is unauthorized. Approve this computer on the device and retry." >&2
            return 1
        fi
        if [[ "$state" == device ]]; then
            boot_completed="$(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
            if [[ "$boot_completed" == 1 ]]; then
                return 0
            fi
        fi
        sleep 2
    done
    echo "Timed out waiting for '$serial' to finish booting." >&2
    return 1
}

device_serial=""
case "$target_mode" in
    device)
        device_serial="$target_value"
        ;;
    tcpip)
        if [[ ! "$target_value" =~ ^(\[[0-9A-Fa-f:.%]+\]|[A-Za-z0-9.-]+):([0-9]{1,5})$ ]]; then
            echo "TCP/IP target must be HOST:PORT (IPv6 hosts must use brackets)." >&2
            exit 2
        fi
        tcp_port="${BASH_REMATCH[2]}"
        if (( 10#$tcp_port < 1 || 10#$tcp_port > 65535 )); then
            echo "TCP/IP port must be between 1 and 65535." >&2
            exit 2
        fi
        connect_result="$(adb connect "$target_value" 2>&1)" || {
            echo "adb connect failed: $connect_result" >&2
            exit 1
        }
        if [[ "$connect_result" == *failed* || "$connect_result" == *cannot* ]]; then
            echo "adb connect failed: $connect_result" >&2
            exit 1
        fi
        echo "$connect_result"
        device_serial="$target_value"
        ;;
    avd)
        avd_name_pattern='^[A-Za-z0-9._ -]+$'
        if [[ ! "$target_value" =~ $avd_name_pattern ]]; then
            echo "AVD names may contain letters, numbers, spaces, dots, underscores, and hyphens." >&2
            exit 2
        fi
        device_serial="$(find_running_avd "$target_value" || true)"
        if [[ -z "$device_serial" ]]; then
            emulator_command="$(resolve_emulator_command)" || {
                echo "The Android emulator command was not found. Add the SDK emulator directory to PATH or ANDROID_SDK_ROOT." >&2
                exit 1
            }
            echo "Starting installed emulator '$target_value'…"
            "$emulator_command" -avd "$target_value" >/dev/null 2>&1 &
            for ((attempt = 0; attempt < 120; attempt++)); do
                device_serial="$(find_running_avd "$target_value" || true)"
                [[ -n "$device_serial" ]] && break
                sleep 2
            done
            if [[ -z "$device_serial" ]]; then
                echo "Timed out waiting for AVD '$target_value' to appear in adb." >&2
                exit 1
            fi
        fi
        ;;
    "")
        ready_devices="$(get_ready_devices)"
        ready_count=0
        while read -r serial; do
            [[ -n "${serial:-}" ]] || continue
            device_serial="$serial"
            ready_count=$((ready_count + 1))
        done <<< "$ready_devices"
        if [[ "$ready_count" -ne 1 ]]; then
            echo "Expected exactly one ready Android target; found $ready_count. Use --device, --tcpip, or --avd." >&2
            exit 1
        fi
        ;;
    *)
        usage
        exit 2
        ;;
esac

if [[ -z "$device_serial" ]]; then
    echo "No adb target was selected." >&2
    exit 1
fi

if ! wait_for_target "$device_serial"; then
    exit 1
fi

device_sdk="$(adb -s "$device_serial" shell getprop ro.build.version.sdk | tr -d '\r')"
if [[ ! "$device_sdk" =~ ^[0-9]+$ ]] || (( device_sdk < 26 )); then
    echo "Selected target must run Android API 26 or newer; reported API: '${device_sdk:-unknown}'." >&2
    exit 1
fi

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
apk_directory="$repo_root/app/build/outputs/apk/standard/debug"

echo "Building Folio standardDebug for $device_serial (API $device_sdk)…"
cd "$repo_root"
./gradlew :app:assembleStandardDebug

shopt -s nullglob
apk_candidates=("$apk_directory"/*-universal.apk)
if [[ ${#apk_candidates[@]} -ne 1 ]]; then
    echo "Expected one standardDebug universal APK in '$apk_directory'; found ${#apk_candidates[@]}." >&2
    exit 1
fi
apk_path="${apk_candidates[0]}"

echo "Installing the debug APK while preserving app data…"
adb -s "$device_serial" install -r "$apk_path"
echo "Launching Folio…"
adb -s "$device_serial" shell am start -n com.folio/com.folio.app.MainActivity

if command -v scrcpy >/dev/null 2>&1; then
    echo "Opening the live preview in scrcpy…"
    scrcpy --serial "$device_serial" --video-codec=h265 --max-fps=60 --window-title="Folio 1.0 Live Preview" >/dev/null 2>&1 &
else
    echo "scrcpy was not found; Folio is running on $device_serial without a desktop mirror."
fi
