from __future__ import annotations

import hmac
import json
import os
import time
from typing import Literal
from urllib.parse import urlparse

import httpx
from dotenv import load_dotenv
from fastapi import Depends, FastAPI, Header, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

load_dotenv()

BASE_URL = os.getenv("REMOTE_API_BASE_URL", "").rstrip("/")
API_KEY = os.getenv("REMOTE_API_KEY", "")
APP_TOKEN = os.getenv("APP_ACCESS_TOKEN", "")
NARRATOR_MODEL = os.getenv("REMOTE_NARRATOR_MODEL", "")
ORCHESTRATOR_MODEL = os.getenv("REMOTE_ORCHESTRATOR_MODEL", "")
TIMEOUT = float(os.getenv("REMOTE_TIMEOUT_SECONDS", "180"))

app = FastAPI(title="HYBRID AI Remote Inference Experiment", version="0.1.0")


class GenerateRequest(BaseModel):
    role: Literal["narrator", "orchestrator"]
    system: str = Field(min_length=1, max_length=12000)
    prompt: str = Field(min_length=1, max_length=40000)
    temperature: float = Field(default=0.8, ge=0.0, le=2.0)
    max_tokens: int = Field(default=600, ge=1, le=4096)


def require_client_token(authorization: str | None = Header(default=None)) -> None:
    if not APP_TOKEN:
        raise HTTPException(503, "Gateway sin APP_ACCESS_TOKEN configurado")
    supplied = authorization or ""
    expected = f"Bearer {APP_TOKEN}"
    if not hmac.compare_digest(supplied, expected):
        raise HTTPException(401, "No autorizado")


def configuration_error() -> str | None:
    parsed = urlparse(BASE_URL)
    if parsed.scheme != "https" or not parsed.hostname:
        return "REMOTE_API_BASE_URL debe ser una URL HTTPS válida"
    if not API_KEY:
        return "Falta REMOTE_API_KEY"
    if not APP_TOKEN or len(APP_TOKEN) < 32:
        return "APP_ACCESS_TOKEN debe tener al menos 32 caracteres"
    if not NARRATOR_MODEL or not ORCHESTRATOR_MODEL:
        return "Configura ambos identificadores de modelo"
    return None


@app.get("/health")
def health():
    error = configuration_error()
    return {
        "ok": error is None,
        "mode": "remote-experiment",
        "narrator_configured": bool(NARRATOR_MODEL),
        "orchestrator_configured": bool(ORCHESTRATOR_MODEL),
        "provider_https": BASE_URL.startswith("https://"),
        "configuration_error": error,
    }


@app.post("/api/generate/stream")
async def generate_stream(
    request: GenerateRequest,
    _: None = Depends(require_client_token),
):
    error = configuration_error()
    if error:
        raise HTTPException(503, error)

    model = NARRATOR_MODEL if request.role == "narrator" else ORCHESTRATOR_MODEL
    url = BASE_URL + "/chat/completions"
    payload = {
        "model": model,
        "messages": [
            {"role": "system", "content": request.system},
            {"role": "user", "content": request.prompt},
        ],
        "temperature": request.temperature,
        "max_tokens": request.max_tokens,
        "stream": True,
    }

    async def events():
        started = time.perf_counter()
        first_token_ms: float | None = None
        try:
            timeout = httpx.Timeout(TIMEOUT, connect=15.0)
            async with httpx.AsyncClient(timeout=timeout, trust_env=False) as client:
                async with client.stream(
                    "POST",
                    url,
                    headers={
                        "Authorization": f"Bearer {API_KEY}",
                        "Content-Type": "application/json",
                        "Accept": "text/event-stream",
                    },
                    json=payload,
                ) as response:
                    if response.status_code >= 400:
                        yield "event: error\ndata: {\"message\":\"El proveedor remoto ha rechazado la petición\"}\n\n"
                        return

                    async for line in response.aiter_lines():
                        if not line.startswith("data:"):
                            continue
                        raw = line[5:].strip()
                        if not raw:
                            continue
                        if raw == "[DONE]":
                            elapsed = (time.perf_counter() - started) * 1000
                            metrics = {
                                "first_token_ms": round(first_token_ms, 2) if first_token_ms is not None else None,
                                "total_ms": round(elapsed, 2),
                            }
                            yield "event: done\ndata: " + json.dumps(metrics) + "\n\n"
                            return
                        try:
                            chunk = json.loads(raw)
                            choices = chunk.get("choices") or []
                            delta = choices[0].get("delta", {}) if choices else {}
                            text = delta.get("content")
                            if isinstance(text, str) and text:
                                if first_token_ms is None:
                                    first_token_ms = (time.perf_counter() - started) * 1000
                                yield "event: token\ndata: " + json.dumps({"text": text}, ensure_ascii=False) + "\n\n"
                        except (ValueError, TypeError, IndexError):
                            continue

            elapsed = (time.perf_counter() - started) * 1000
            metrics = {
                "first_token_ms": round(first_token_ms, 2) if first_token_ms is not None else None,
                "total_ms": round(elapsed, 2),
            }
            yield "event: done\ndata: " + json.dumps(metrics) + "\n\n"
        except httpx.TimeoutException:
            yield "event: error\ndata: {\"message\":\"Tiempo de espera agotado en el proveedor remoto\"}\n\n"
        except httpx.HTTPError:
            yield "event: error\ndata: {\"message\":\"No se pudo conectar con el proveedor remoto\"}\n\n"

    return StreamingResponse(
        events(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache, no-transform",
            "X-Accel-Buffering": "no",
        },
    )
