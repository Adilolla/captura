"""Private, CPU-only PP-OCR worker. Inputs are image bytes, never URLs."""
import os
import tempfile
from functools import lru_cache
from fastapi import FastAPI, HTTPException, Request

app = FastAPI(title="Captura private OCR worker", docs_url=None, redoc_url=None)


@lru_cache(maxsize=1)
def pipeline():
    from paddleocr import PaddleOCR
    return PaddleOCR(
        text_detection_model_name="PP-OCRv6_small_det",
        text_recognition_model_name="PP-OCRv6_small_rec",
        use_doc_orientation_classify=False,
        use_doc_unwarping=False,
        use_textline_orientation=False,
        device="cpu",
        enable_hpi=os.getenv("CAPTURA_OCR_HPI", "false").lower() == "true",
    )


@app.get("/health")
def health():
    return {"status": "ok", "model": "PP-OCRv6-small", "loaded": pipeline.cache_info().currsize > 0}


@app.post("/ocr")
async def ocr(request: Request):
    image = await request.body()
    if not image or len(image) > 32 * 1024 * 1024:
        raise HTTPException(400, "Invalid image size")
    path = None
    try:
        with tempfile.NamedTemporaryFile(suffix=".png", delete=False) as temp:
            temp.write(image)
            path = temp.name
        output = pipeline().predict(path)
        lines = []
        for page in output:
            lines.extend(str(value) for value in page.get("rec_texts", []))
        return {"text": "\n".join(lines)[:30000]}
    except Exception as exc:
        # Do not return private image contents or stack traces to the caller.
        raise HTTPException(503, "OCR is unavailable") from exc
    finally:
        if path and os.path.exists(path):
            os.unlink(path)
