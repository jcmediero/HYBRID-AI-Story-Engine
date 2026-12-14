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

APP_TOKEN = os.getenv("APP_ACCESS_TOKEN", "")
TIMEOUT = float(os.getenv("REMOTE_TIMEOUT_SECONDS", "180"))

app = FastAPI(title="HYBRID AI Remote Inference Experiment", version="0.2.0")


class GenerateRequest(BaseModel):
    role: Literal["narrator", "orchestrator"]
    provider_id: str = Field(default="default", min_length=1, max_length=64)
    model_id: str | None = Field(default=None, max_length=200)
    system: str = Field(min_length=1, max_length=12000)
    prompt: str = Field(min_length=1, max_length=40000)
    temperature: float = Field(default=0.8, ge=0.0, le=2.0)
    max_tokens: int = Field(default=600, ge=1, le=4096)


def require_client_token(authorization: str | None = Header(default=None)) -> None:
    if not APP_TOKEN:
        raise HTTPException(503, "Gateway sin APP_ACCESS_TOKEN configurado")
    if not hmac.compare_digest(authorization or "", f"Bearer {APP_TOKEN}"):
        raise HTTPException(401, "No autorizado")


def load_providers() -> dict:
    raw = os.getenv("REMOTE_PROVIDERS_JSON", "").strip()
    if raw:
        try:
            providers = json.loads(raw)
            if not isinstance(providers, dict):
                raise ValueError("REMOTE_PROVIDERS_JSON debe ser un objeto JSON")
            return providers
        except (json.JSONDecodeError, ValueError):
            return {}

    # Backward-compatible single-provider configuration.
    return {
        "default": {
            "name": "Proveedor predeterminado",
            "base_url": os.getenv("REMOTE_API_BASE_URL", "").rstrip("/"),
            "api_key": os.getenv("REMOTE_API_KEY", ""),
            "models": {
                "narrator": [os.getenv("REMOTE_NARRATOR_MODEL", "")],
                "orchestrator": [os.getenv("REMOTE_ORCHESTRATOR_MODEL", "")],
            },
        }
    }


def provider_error(provider: dict) -> str | None:
    parsed = urlparse(str(provider.get("base_url", "")))
    if parsed.scheme != "https" or not parsed.hostname:
        return "El proveedor debe utilizar una URL HTTPS válida"
    if not provider.get("api_key"):
        return "Falta la clave API del proveedor"
    models = provider.get("models", {})
    if not any(models.get(role) for role in ("narrator", "orchestrator")):
        return "El proveedor no tiene modelos configurados"
    return None


def public_catalog() -> list[dict]:
    catalog = []
    for provider_id, provider in load_providers().items():
        if not isinstance(provider, dict) or provider_error(provider):
            continue
        models = provider.get("models", {})
        catalog.append({
            "id": provider_id,
            "name": str(provider.get("name") or provider_id),
            "narrator_models": models.get("narrator", []),
            "orchestrator_models": models.get("orchestrator", []),
        })
    return catalog


@app.get("/health")
def health():
    providers = public_catalog()
    return {
        "ok": bool(providers) and bool(APP_TOKEN) and len(APP_TOKEN) >= 32,
        "mode": "remote-experiment",
        "providers_available": len(providers),
        "configuration_error": None if providers and len(APP_TOKEN) >= 32 else
            "Configura al menos un proveedor HTTPS, sus modelos y un APP_ACCESS_TOKEN de 32 caracteres.",
    }


@app.get("/api/providers")
def list_providers(_: None = Depends(require_client_token)):
    # Only public model/provider identifiers are returned. API keys are never exposed.
    return {"providers": public_catalog()}


@app.post("/api/generate/stream")
async def generate_stream(
    request: GenerateRequest,
    _: None = Depends(require_client_token),
):
    providers = load_providers()
    provider = providers.get(request.provider_id)
    if not isinstance(provider, dict):
        raise HTTPException(404, "Proveedor no disponible")

    error = provider_error(provider)
    if error:
        raise HTTPException(503, error)

    allowed_models = provider.get("models", {}).get(request.role, [])
    model = request.model_id or (allowed_models[0] if allowed_models else "")
    if not model or model not in allowed_models:
        raise HTTPException(400, "El modelo solicitado no está habilitado para este rol")

    base_url = str(provider["base_url"]).rstrip("/")
    url = base_url + "/chat/completions"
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
                        "Authorization": f"Bearer {provider['api_key']}",
                        "Content-Type": "application/json",
                        "Accept": "text/event-stream",
                    },
                    json=payload,
                ) as response:
                    if response.status_code >= 400:
                        yield "event: error\\ndata: {\"message\":\"El proveedor remoto ha rechazado la petición\"}\\n\\n"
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
                            yield "event: done\\ndata: " + json.dumps(metrics) + "\\n\\n"
                            return
                        try:
                            chunk = json.loads(raw)
                            choices = chunk.get("choices") or []
                            delta = choices[0].get("delta", {}) if choices else {}
                            text = delta.get("content")
                            if isinstance(text, str) and text:
                                if first_token_ms is None:
                                    first_token_ms = (time.perf_counter() - started) * 1000
                                yield "event: token\\ndata: " + json.dumps({"text": text}, ensure_ascii=False) + "\\n\\n"
                        except (ValueError, TypeError, IndexError):
                            continue

            elapsed = (time.perf_counter() - started) * 1000
            metrics = {
                "first_token_ms": round(first_token_ms, 2) if first_token_ms is not None else None,
                "total_ms": round(elapsed, 2),
            }
            yield "event: done\\ndata: " + json.dumps(metrics) + "\\n\\n"
        except httpx.TimeoutException:
            yield "event: error\\ndata: {\"message\":\"Tiempo de espera agotado en el proveedor remoto\"}\\n\\n"
        except httpx.HTTPError:
            yield "event: error\\ndata: {\"message\":\"No se pudo conectar con el proveedor remoto\"}\\n\\n"

    return StreamingResponse(
        events(),
        media_type="text/event-stream",
        headers={
            "Cache-Control": "no-cache, no-transform",
            "X-Accel-Buffering": "no",
        },
    )
