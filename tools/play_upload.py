"""Upload an AAB to a Google Play track (used by .github/workflows/release-to-play.yml).

Auth: Application Default Credentials (google-github-actions/auth sets them up keyless).
The service account must be invited in Play Console with release rights for the app.
"""
import argparse
import socket
import sys

import google.auth
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload

SCOPE = "https://www.googleapis.com/auth/androidpublisher"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("package")
    ap.add_argument("aab")
    ap.add_argument("--track", default="production")
    ap.add_argument("--notes", default="Bug fixes and improvements.")
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()

    socket.setdefaulttimeout(600)  # AAB is ~50 MB; the 60 s default times out
    creds, _ = google.auth.default(scopes=[SCOPE])
    edits = build("androidpublisher", "v3", credentials=creds, cache_discovery=False).edits()

    edit_id = edits.insert(packageName=a.package, body={}).execute()["id"]
    print(f"edit {edit_id} opened for {a.package}")
    try:
        media = MediaFileUpload(a.aab, mimetype="application/octet-stream", resumable=True, chunksize=8 * 1024 * 1024)
        req = edits.bundles().upload(packageName=a.package, editId=edit_id, media_body=media)
        bundle = None
        while bundle is None:
            status, bundle = req.next_chunk(num_retries=5)
            if status:
                print(f"  upload {int(status.progress() * 100)}%")
        vc = str(bundle["versionCode"])
        print(f"uploaded AAB, versionCode {vc}")
        edits.tracks().update(
            packageName=a.package, editId=edit_id, track=a.track,
            body={"track": a.track, "releases": [{
                "versionCodes": [vc],
                "status": "completed",
                "releaseNotes": [{"language": "en-US", "text": a.notes}],
            }]},
        ).execute()
        if a.dry_run:
            edits.validate(packageName=a.package, editId=edit_id).execute()
            print(f"DRY RUN OK: versionCode {vc} would go to '{a.track}'. Nothing released.")
            edits.delete(packageName=a.package, editId=edit_id).execute()
            return 0
        edits.commit(packageName=a.package, editId=edit_id).execute()
        print(f"RELEASED: versionCode {vc} sent to '{a.track}' (goes through Play review).")
        return 0
    except Exception:
        try:
            edits.delete(packageName=a.package, editId=edit_id).execute()
        except Exception:
            pass
        raise


if __name__ == "__main__":
    sys.exit(main())
