"""Exercise upload -> real worker OCR -> field provenance using synthetic data."""
import json
import os
import time
import urllib.request
from pathlib import Path

base = os.getenv("CAPTURA_SMOKE_API_URL", "http://127.0.0.1:8080")


def request(path, data=None, headers=None):
    req = urllib.request.Request(base + path, data=data, headers=headers or {})
    with urllib.request.urlopen(req, timeout=120) as response:
        return json.load(response)


project = request("/api/projects", b'{"notes":""}', {"Content-Type": "application/json"})
project_id, token = project["id"], project["draftToken"]
image = (Path(__file__).parent / "generated/unlabeled-card.png").read_bytes()
boundary = "captura-synthetic-fixture"
body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"role\"\r\n\r\nDOCUMENT\r\n"
        f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"synthetic-card.png\"\r\n"
        "Content-Type: image/png\r\n\r\n").encode() + image + f"\r\n--{boundary}--\r\n".encode()
asset = request(f"/api/projects/{project_id}/assets", body, {"Content-Type": f"multipart/form-data; boundary={boundary}", "X-Project-Token": token})
request(f"/api/projects/{project_id}/analyze", b'{"notes":""}', {"Content-Type": "application/json", "X-Project-Token": token})
deadline = time.monotonic() + 120
while time.monotonic() < deadline:
    view = request(f"/api/projects/{project_id}", headers={"X-Project-Token": token})
    if view["state"] == "READY_FOR_CONFIRMATION":
        break
    time.sleep(1)
else:
    raise RuntimeError("OCR workflow timed out")
profile = view["profile"]
assert profile["name"] == "Cedar and Stone Landscaping", profile
assert profile["email"] == "cedar@example.com", profile
assert profile["phone"] == "510-555-0148", profile
assert profile["evidence"]["name"][0]["sourceId"] == asset["id"]
assert profile["evidence"]["name"][0]["status"] == "SUGGESTED"
assert any(run["agentType"] == "OCR" and run["status"] == "SUCCESS" for run in view["runs"])
print("PASS: unlabeled card upload -> PP-OCRv6 -> suggested name and source-linked contacts -> confirmation")
