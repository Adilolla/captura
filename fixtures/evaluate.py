"""Run generated synthetic cards against the local OCR worker and report recall and CER."""
import json
import statistics
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).parent / "generated"
cases = json.loads((ROOT / "manifest.json").read_text())


def distance(a, b):
    row = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        next_row = [i]
        for j, cb in enumerate(b, 1):
            next_row.append(min(next_row[-1] + 1, row[j] + 1, row[j - 1] + (ca != cb)))
        row = next_row
    return row[-1]


results = []
for case in cases:
    started = time.monotonic()
    request = urllib.request.Request("http://127.0.0.1:8091/ocr", data=(ROOT / case["image"]).read_bytes(), headers={"Content-Type": "application/octet-stream"})
    with urllib.request.urlopen(request, timeout=120) as response:
        actual = json.load(response)["text"]
    expected = case["expected"]
    reference = "\n".join([f"Business name: {expected['name']}", f"Industry: {expected['industry']}",
                            "Services: " + ", ".join(expected["services"]),
                            "Email: " + expected["email"], "Phone: " + expected["phone"]])
    results.append({"image": case["image"], "variant": case["variant"],
                    "seconds": round(time.monotonic() - started, 3),
                    "character_error_rate": round(distance(reference, actual) / max(1, len(reference)), 4),
                    "name_found": expected["name"].lower() in actual.lower(),
                    "email_found": expected["email"].lower() in actual.lower(),
                    "phone_found": expected["phone"] in actual})
    print(f"{len(results)}/{len(cases)} {case['image']}: {results[-1]['seconds']}s", flush=True)
times = sorted(result["seconds"] for result in results)
summary = {"case_count": len(results), "mean_character_error_rate": round(statistics.mean(r["character_error_rate"] for r in results), 4),
           "name_recall": sum(r["name_found"] for r in results) / len(results),
           "email_recall": sum(r["email_found"] for r in results) / len(results),
           "phone_recall": sum(r["phone_found"] for r in results) / len(results),
           "p50_seconds": statistics.median(times), "p95_seconds": times[int(.95 * (len(times) - 1))]}
(ROOT / "report.json").write_text(json.dumps({"summary": summary, "cases": results}, indent=2) + "\n")
print(json.dumps(summary, indent=2))
