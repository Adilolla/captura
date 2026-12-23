FROM python:3.11-slim
RUN apt-get update && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY worker/requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY worker/app.py ./
RUN groupadd --system captura && useradd --system --gid captura captura && mkdir -p /var/lib/captura-ocr && chown captura:captura /var/lib/captura-ocr
ENV PADDLE_PDX_CACHE_HOME=/var/lib/captura-ocr/paddle HF_HOME=/var/lib/captura-ocr/huggingface PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
USER captura
EXPOSE 8091
CMD ["uvicorn", "app:app", "--host", "0.0.0.0", "--port", "8091"]
