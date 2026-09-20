#!/usr/bin/env python3
"""Verify the 1.0.0 ARM64 release keeps the official native runtime set."""

from pathlib import Path
import sys
import zipfile


EXPECTED_ARM64_LIBS = {
    "libandroidx.graphics.path.so",
    "libass.so",
    "libasskt.so",
    "libavcodec.so",
    "libavdevice.so",
    "libavfilter.so",
    "libavformat.so",
    "libavutil.so",
    "libc++_shared.so",
    "libconscrypt_jni.so",
    "libdatastore_shared_counter.so",
    "libdovi_bridge.so",
    "libffmpegJNI.so",
    "libgav1JNI.so",
    "libiamf.so",
    "libiamfJNI.so",
    "libmedia3_exoplayer_jni.so",
    "libmediainfo.so",
    "libmpeghJNI.so",
    "libmpv.so",
    "libplayer.so",
    "libquickjs.so",
    "libsentry-android.so",
    "libsentry.so",
    "libswresample.so",
    "libswscale.so",
    "libtorrserver.so",
    "libxml2.so",
}


def main() -> None:
    apk = Path(sys.argv[1])
    with zipfile.ZipFile(apk) as archive:
        prefix = "lib/arm64-v8a/"
        actual = {
            Path(name).name
            for name in archive.namelist()
            if name.startswith(prefix) and name.endswith(".so")
        }
        missing = EXPECTED_ARM64_LIBS - actual
        unexpected = actual - EXPECTED_ARM64_LIBS
        if missing or unexpected:
            raise SystemExit(
                f"ARM64 native parity failed; missing={sorted(missing)}, "
                f"unexpected={sorted(unexpected)}"
            )

        dovi = archive.read(prefix + "libdovi_bridge.so")
        markers = (
            b"dovi-bridge-libdovi-capi-0.2",
            b"native conversion path: libdovi linked",
        )
        if not all(marker in dovi for marker in markers):
            raise SystemExit("libdovi_bridge.so is present but real libdovi is not linked")

    print(f"Native parity OK: {apk.name} ({len(actual)} ARM64 libraries)")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: verify-custom-apk.py path/to/arm64.apk")
    main()
