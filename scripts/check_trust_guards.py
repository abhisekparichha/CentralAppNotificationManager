#!/usr/bin/env python3
"""CI trust guard enforcing PLAN.md §8b structural privacy commitments."""
import pathlib
import sys
import xml.etree.ElementTree as ET

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

FORBIDDEN_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.QUERY_ALL_PACKAGES",
    "android.permission.READ_SMS",
    "android.permission.READ_CONTACTS",
    "android.permission.READ_PHONE_STATE",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
}

FORBIDDEN_DEPENDENCIES = (
    "okhttp",
    "retrofit",
    "firebase",
    "grpc",
    "play-services-ads",
    "gms-ads",
    "crashlytics",
    "mixpanel",
    "amplitude",
    "sentry",
)


def check_manifest(manifest_path: pathlib.Path) -> list[str]:
    errors: list[str] = []
    tree = ET.parse(manifest_path)
    root = tree.getroot()

    for perm in root.findall("uses-permission"):
        name = perm.attrib.get(f"{ANDROID_NS}name", "")
        if name in FORBIDDEN_PERMISSIONS:
            errors.append(f"{manifest_path}: forbidden permission {name}")

    app = root.find("application")
    if app is not None:
        allow_backup = app.attrib.get(f"{ANDROID_NS}allowBackup", "true")
        if allow_backup.lower() != "false":
            errors.append(f"{manifest_path}: android:allowBackup must be 'false' (found '{allow_backup}')")

        for service in app.findall("service"):
            perm = service.attrib.get(f"{ANDROID_NS}permission", "")
            if "BIND_ACCESSIBILITY_SERVICE" in perm:
                errors.append(f"{manifest_path}: AccessibilityService is forbidden in v1")

    return errors


def check_dependencies(repo_root: pathlib.Path) -> list[str]:
    errors: list[str] = []
    toml = repo_root / "gradle" / "libs.versions.toml"
    if toml.exists():
        content = toml.read_text(encoding="utf-8").lower()
        for token in FORBIDDEN_DEPENDENCIES:
            if token in content:
                errors.append(f"{toml}: forbidden networking/analytics dependency token '{token}'")
    return errors


def main() -> int:
    repo_root = pathlib.Path(__file__).resolve().parent.parent
    manifests = list(repo_root.glob("app/build/intermediates/merged_manifest/**/AndroidManifest.xml"))
    if not manifests:
        manifests = [repo_root / "app" / "src" / "main" / "AndroidManifest.xml"]

    errors: list[str] = []
    for manifest in manifests:
        errors.extend(check_manifest(manifest))
    errors.extend(check_dependencies(repo_root))

    if errors:
        print("TRUST GUARD FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print(f"TRUST GUARD PASSED: checked {len(manifests)} manifest(s) and gradle/libs.versions.toml")
    return 0


if __name__ == "__main__":
    sys.exit(main())
