#!/usr/bin/env python3
"""Verify the 1.0.0 ARM64 release keeps the official native runtime set."""

from pathlib import Path
import sys
import zipfile


EXPECTED_NATIVE_LIBS = {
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
        abis_found = set()
        for name in archive.namelist():
            if name.startswith("lib/") and "/" in name[4:]:
                abis_found.add(name[4:].split("/")[0])

        if not abis_found:
            raise SystemExit(f"No native libraries found in {apk.name}")

        for abi in sorted(abis_found):
            prefix = f"lib/{abi}/"
            actual = {
                Path(name).name
                for name in archive.namelist()
                if name.startswith(prefix) and name.endswith(".so")
            }
            missing = EXPECTED_NATIVE_LIBS - actual
            unexpected = actual - EXPECTED_NATIVE_LIBS
            if missing or unexpected:
                raise SystemExit(
                    f"{abi} native parity failed; missing={sorted(missing)}, "
                    f"unexpected={sorted(unexpected)}"
                )

            dovi = archive.read(prefix + "libdovi_bridge.so")
            markers = (
                b"dovi-bridge-libdovi-capi-0.2",
                b"native conversion path: libdovi linked",
            )
            if not all(marker in dovi for marker in markers):
                raise SystemExit(f"libdovi_bridge.so ({abi}) is present but real libdovi is not linked")

    print(f"Native parity OK: {apk.name} (ABIs: {', '.join(sorted(abis_found))})")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("usage: verify-custom-apk.py path/to/apk")
    main()

