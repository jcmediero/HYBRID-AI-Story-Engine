from __future__ import annotations

import os, sqlite3, uuid, json, re, ipaddress
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional
from urllib.parse import urlparse

import httpx
from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field

load_dotenv()
DB_PATH = os.getenv("DATABASE_PATH", "./story_engine.db")
BASE = Path(__file__).parent

def now() -> str:
    return datetime.now(timezone.utc).isoformat()

def db():
    con = sqlite3.connect(DB_PATH)
    con.row_factory = sqlite3.Row
    con.execute("PRAGMA foreign_keys=ON")
    return con

def init_db():
    Path(DB_PATH).parent.mkdir(parents=True, exist_ok=True)
    with db() as c:
        c.executescript("""
        PRAGMA journal_mode=WAL;
        CREATE TABLE IF NOT EXISTS stories(
          id TEXT PRIMARY KEY, title TEXT NOT NULL, premise TEXT DEFAULT '',
          settings TEXT DEFAULT '{}', created_at TEXT NOT NULL, updated_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS messages(
          id TEXT PRIMARY KEY, story_id TEXT NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
          role TEXT NOT NULL CHECK(role IN ('user','assistant')),
          content TEXT NOT NULL, provider TEXT DEFAULT '', created_at TEXT NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_messages_story ON messages(story_id, created_at);
        CREATE TABLE IF NOT EXISTS memories(
          id TEXT PRIMARY KEY, story_id TEXT NOT NULL REFERENCES stories(id) ON DELETE CASCADE, category TEXT NOT NULL,
          content TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'proposed',
          importance INTEGER NOT NULL DEFAULT 3, source_message_id TEXT,
          created_at TEXT NOT NULL, updated_at TEXT NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_memories_story ON memories(story_id, status);
        CREATE TABLE IF NOT EXISTS chapters(
          id TEXT PRIMARY KEY, story_id TEXT NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
          chapter_number INTEGER NOT NULL, title TEXT NOT NULL, summary TEXT DEFAULT '',
          status TEXT NOT NULL DEFAULT 'open', created_at TEXT NOT NULL, updated_at TEXT NOT NULL,
          UNIQUE(story_id, chapter_number)
        );
        CREATE TABLE IF NOT EXISTS characters(
          id TEXT PRIMARY KEY, story_id TEXT NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
          name TEXT NOT NULL, profile TEXT NOT NULL DEFAULT '', traits TEXT NOT NULL DEFAULT '[]',
          goals TEXT NOT NULL DEFAULT '', status TEXT NOT NULL DEFAULT 'active',
          created_at TEXT NOT NULL, updated_at TEXT NOT NULL, UNIQUE(story_id, name)
        );
        CREATE TABLE IF NOT EXISTS relationships(
          id TEXT PRIMARY KEY, story_id TEXT NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
          character_a_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
          character_b_id TEXT NOT NULL REFERENCES characters(id) ON DELETE CASCADE,
          description TEXT NOT NULL, updated_at TEXT NOT NULL,
          UNIQUE(story_id, character_a_id, character_b_id)
        );
        CREATE TABLE IF NOT EXISTS timeline_events(
          id TEXT PRIMARY KEY, story_id TEXT NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
          event_date TEXT DEFAULT '', description TEXT NOT NULL, importance INTEGER NOT NULL DEFAULT 3,
          character_ids TEXT NOT NULL DEFAULT '[]', source TEXT DEFAULT 'manual',
          created_at TEXT NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_chapters_story ON chapters(story_id, chapter_number);
        CREATE INDEX IF NOT EXISTS idx_characters_story ON characters(story_id, status);
        CREATE INDEX IF NOT EXISTS idx_timeline_story ON timeline_events(story_id, importance DESC, created_at DESC);
        """)
        # Additive migrations: preserve databases created by Alpha 0.2–0.4.
        message_cols = {r[1] for r in c.execute("PRAGMA table_info(messages)").fetchall()}
        if "chapter_id" not in message_cols:
            c.execute("ALTER TABLE messages ADD COLUMN chapter_id TEXT REFERENCES chapters(id) ON DELETE SET NULL")
        story_cols = {r[1] for r in c.execute("PRAGMA table_info(stories)").fetchall()}
        if "active_chapter_id" not in story_cols:
            c.execute("ALTER TABLE stories ADD COLUMN active_chapter_id TEXT REFERENCES chapters(id) ON DELETE SET NULL")
        memory_cols = {r[1] for r in c.execute("PRAGMA table_info(memories)").fetchall()}
        if "conflicts_with" not in memory_cols:
            c.execute("ALTER TABLE memories ADD COLUMN conflicts_with TEXT NOT NULL DEFAULT '[]'")
        c.execute("CREATE INDEX IF NOT EXISTS idx_messages_chapter ON messages(chapter_id, created_at)")

class StoryCreate(BaseModel):
    title: str = Field(min_length=1, max_length=160)
    premise: str = Field(default="", max_length=12000)
    settings: dict = Field(default_factory=lambda: {
        "mode": "hybrid", "memory_mode": "automatic_control",
        "generation": "multiple", "creative_guardrails": "provider_policy_only"
    })

class TurnIn(BaseModel):
    content: str = Field(min_length=1, max_length=20000)
    narrative_provider: Optional[str] = None

class MemoryIn(BaseModel):
    category: str = Field(default="fact", min_length=1, max_length=40)
    content: str = Field(min_length=1, max_length=4000)
    status: str = "proposed"
    importance: int = Field(default=3, ge=1, le=5)

class MemoryPatch(BaseModel):
    status: Optional[str] = None
    content: Optional[str] = Field(default=None, min_length=1, max_length=4000)
    importance: Optional[int] = Field(default=None, ge=1, le=5)

class CharacterIn(BaseModel):
    name: str = Field(min_length=1, max_length=100)
    profile: str = Field(default="", max_length=5000)
    traits: list[str] = Field(default_factory=list, max_length=30)
    goals: str = Field(default="", max_length=2000)
    status: str = "active"

class CharacterPatch(BaseModel):
    profile: Optional[str] = Field(default=None, max_length=5000)
    traits: Optional[list[str]] = Field(default=None, max_length=30)
    goals: Optional[str] = Field(default=None, max_length=2000)
    status: Optional[str] = None

class ChapterIn(BaseModel):
    chapter_number: int = Field(ge=1)
    title: str = Field(min_length=1, max_length=160)

class ChapterSummaryIn(BaseModel):
    summary: Optional[str] = Field(default=None, max_length=10000)

class ActiveChapterIn(BaseModel):
    chapter_id: Optional[str] = None

class TimelineEventIn(BaseModel):
    event_date: str = Field(default="", max_length=100)
    description: str = Field(min_length=1, max_length=4000)
    importance: int = Field(default=3, ge=1, le=5)
    character_ids: list[str] = Field(default_factory=list, max_length=50)

@asynccontextmanager
async def lifespan(_: FastAPI):
    init_db()
    yield

app = FastAPI(title="HYBRID AI Story Engine", version="0.5.0", lifespan=lifespan)
app.mount("/static", StaticFiles(directory=BASE / "static"), name="static")

@app.get("/")
def home():
    return FileResponse(BASE / "static" / "index.html")

@app.get("/api/health")
def health():
    return {"ok": True, "version": "0.5.0-local", "database": DB_PATH,
            "mode": "local-first", "network_policy": "loopback-model-endpoints-only",
            "orchestrator": os.getenv("ORCHESTRATOR_BASE_URL", "http://127.0.0.1:8081"),
            "narrator": os.getenv("NARRATIVE_BASE_URL", "http://127.0.0.1:8082")}

@app.post("/api/stories")
def create_story(data: StoryCreate):
    title = data.title.strip()
    if not title:
        raise HTTPException(422, "El título no puede estar vacío")
    sid, ts = str(uuid.uuid4()), now()
    with db() as c:
        c.execute("INSERT INTO stories(id,title,premise,settings,created_at,updated_at) VALUES(?,?,?,?,?,?)",
                  (sid, title, data.premise, json.dumps(data.settings), ts, ts))
    return {"id": sid, "title": title, "premise": data.premise, "settings": data.settings}

@app.get("/api/stories")
def list_stories():
    with db() as c:
        rows = c.execute("SELECT * FROM stories ORDER BY updated_at DESC").fetchall()
    return [dict(r) for r in rows]

@app.get("/api/stories/{story_id}")
def get_story(story_id: str):
    with db() as c:
        r = c.execute("SELECT * FROM stories WHERE id=?", (story_id,)).fetchone()
    if not r: raise HTTPException(404, "Historia no encontrada")
    d = dict(r); d["settings"] = json.loads(d["settings"])
    return d

def tokenize(s: str):
    return set(re.findall(r"\w{3,}", s.lower()))

def retrieve_memories(story_id: str, query: str):
    q = tokenize(query)
    with db() as c:
        rows = c.execute("""
          SELECT * FROM memories WHERE story_id=? AND status IN ('approved','pinned')
          ORDER BY importance DESC, updated_at DESC
        """, (story_id,)).fetchall()
    scored = []
    for r in rows:
        words = tokenize(r["content"])
        score = len(q & words) / max(1, len(q | words))
        if r["status"] == "pinned": score += 1.0
        scored.append((score, dict(r)))
    scored.sort(key=lambda x: (x[0], x[1]["importance"]), reverse=True)
    return [x[1] for x in scored[:int(os.getenv("MAX_CONTEXT_MEMORIES", "12"))]]

def recent_messages(story_id: str):
    with db() as c:
        rows = c.execute("""
          SELECT role,content FROM messages WHERE story_id=?
          ORDER BY created_at DESC LIMIT ?
        """, (story_id, int(os.getenv("MAX_RECENT_MESSAGES", "16")))).fetchall()
    return [dict(r) for r in reversed(rows)]

def local_endpoint(name: str, default: str) -> str:
    """Only permit loopback model servers; prevent accidental cloud egress."""
    raw = os.getenv(name, default).rstrip("/")
    parsed = urlparse(raw)
    if parsed.scheme not in {"http", "https"} or not parsed.hostname:
        raise RuntimeError(f"{name} debe ser una URL local válida")
    host = parsed.hostname.lower()
    if host not in {"localhost"} and not host.endswith(".localhost"):
        try:
            if not ipaddress.ip_address(host).is_loopback:
                raise RuntimeError(f"{name}: solo se permiten direcciones localhost/loopback")
        except ValueError:
            raise RuntimeError(f"{name}: solo se permiten direcciones localhost/loopback")
    if parsed.scheme == "https":
        raise RuntimeError("Usa HTTP local; no se necesita TLS dentro del dispositivo")
    return raw

async def call_local_model(base_url: str, model: str, system: str, prompt: str, timeout: int = 240) -> str:
    base = local_endpoint("MODEL_ENDPOINT_OVERRIDE", base_url)
    async with httpx.AsyncClient(timeout=timeout, trust_env=False) as client:
        res = await client.post(base + "/v1/chat/completions",
            json={"model": model, "messages": [
                {"role": "system", "content": system},
                {"role": "user", "content": prompt}
            ], "temperature": 0.8})
        res.raise_for_status()
        data = res.json()
    return data["choices"][0]["message"]["content"].strip()

async def call_orchestrator(system: str, prompt: str) -> str:
    base = local_endpoint("ORCHESTRATOR_BASE_URL", "http://127.0.0.1:8081")
    model = os.getenv("ORCHESTRATOR_MODEL", "local-orchestrator")
    return await call_local_model(base, model, system, prompt)

async def call_narrator(system: str, prompt: str) -> str:
    base = local_endpoint("NARRATIVE_BASE_URL", "http://127.0.0.1:8082")
    model = os.getenv("NARRATIVE_MODEL", "local-narrator")
    return await call_local_model(base, model, system, prompt, timeout=360)

def active_chapter(story_id: str):
    with db() as c:
        story = c.execute("SELECT active_chapter_id FROM stories WHERE id=?", (story_id,)).fetchone()
        if not story:
            return None
        chapter_id = story["active_chapter_id"]
        if chapter_id:
            row = c.execute("SELECT * FROM chapters WHERE id=? AND story_id=?", (chapter_id, story_id)).fetchone()
            if row:
                return dict(row)
        row = c.execute("SELECT * FROM chapters WHERE story_id=? AND status='open' ORDER BY chapter_number DESC LIMIT 1", (story_id,)).fetchone()
        return dict(row) if row else None

def detect_memory_conflicts(story_id: str, content: str):
    """Conservative lexical warning; never resolves or rejects canon automatically."""
    words = tokenize(content)
    opposites = [{"vive", "murio"}, {"vivo", "muerto"}, {"casado", "soltero"},
                 {"aliado", "enemigo"}, {"abierto", "cerrado"}, {"desconocido", "conocido"}]
    found = []
    with db() as c:
        rows = c.execute("SELECT id,content FROM memories WHERE story_id=? AND status IN ('approved','pinned')", (story_id,)).fetchall()
    for row in rows:
        old = tokenize(row["content"])
        shared = words & old
        if len(shared) >= 2 and len(shared) / max(1, len(words | old)) >= 0.18:
            opposite_hit = any((g & words) and (g & old) for g in opposites)
            if opposite_hit or len(shared) / max(1, len(words | old)) >= 0.42:
                found.append(row["id"])
    return found

def parse_memory_suggestions(raw: str):
    """Accept only a JSON object with a memories array; malformed output is ignored."""
    try:
        start, end = raw.find("{"), raw.rfind("}")
        if start < 0 or end <= start:
            return []
        payload = json.loads(raw[start:end+1])
        items = payload.get("memories", [])
        if not isinstance(items, list):
            return []
        clean = []
        for item in items[:8]:
            if not isinstance(item, dict):
                continue
            content = str(item.get("content", "")).strip()
            category = str(item.get("category", "fact")).strip()[:40] or "fact"
            if content and len(content) <= 4000:
                clean.append({"content": content, "category": category,
                              "importance": max(1, min(5, int(item.get("importance", 3))))})
        return clean
    except (ValueError, TypeError, json.JSONDecodeError):
        return []

@app.post("/api/stories/{story_id}/active-chapter")
def set_active_chapter(story_id: str, data: ActiveChapterIn):
    get_story(story_id)
    if data.chapter_id:
        with db() as c:
            row = c.execute("SELECT id FROM chapters WHERE id=? AND story_id=?", (data.chapter_id, story_id)).fetchone()
        if not row:
            raise HTTPException(404, "El capítulo no pertenece a esta historia")
    with db() as c:
        c.execute("UPDATE stories SET active_chapter_id=?,updated_at=? WHERE id=?", (data.chapter_id, now(), story_id))
    return {"story_id": story_id, "active_chapter_id": data.chapter_id}

@app.post("/api/stories/{story_id}/turn")
async def story_turn(story_id: str, data: TurnIn):
    story = get_story(story_id)
    user_id, ts = str(uuid.uuid4()), now()

    # Build context from completed turns only. The current user turn is added
    # to SQLite only after both local models have returned successfully.
    mems = retrieve_memories(story_id, data.content)
    history = recent_messages(story_id)
    memory_text = "\n".join(f"- [{m['category']}] {m['content']}" for m in mems) or "(Sin recuerdos aprobados recuperados)"
    history_text = "\n".join(f"{m['role'].upper()}: {m['content']}" for m in history)
    canon = get_narrative_canon(story_id)
    chapter = active_chapter(story_id)
    chapter_context = (f"Capítulo activo {chapter['chapter_number']}: {chapter['title']}\nResumen: {chapter['summary']}" if chapter else "Sin capítulo activo asignado")

    analysis_prompt = f"""
Historia: {story['title']}
Capítulo actual: {chapter_context}
Premisa: {story['premise']}
Recuerdos canónicos recuperados:
{memory_text}
CANON ESTRUCTURADO (personajes, relaciones, cronología y capítulos):
{canon}
CAPÍTULO ACTUAL:
{chapter_context}
Mensajes recientes:
{history_text}

Mensaje actual del usuario: {data.content}

Devuelve una breve ficha de dirección narrativa: estado de escena, personajes presentes,
hechos que no deben contradecirse y objetivos dramáticos. No inventes hechos canónicos.
"""
    try:
        plan = await call_orchestrator(
            "Eres el motor de razonamiento y dirección narrativa. Prioriza continuidad, causalidad y fidelidad al canon. Distingue hechos de hipótesis. Devuelve un plan breve y estructurado.",
            analysis_prompt)
        narrative_system = (
            "Eres el motor de interpretación narrativa. Escribe una escena inmersiva, "
            "coherente y extensa cuando la escena lo pida. Mantén la voz de cada personaje. "
            "Respeta los hechos canónicos y no controles las decisiones del usuario. "
            "No afirmes que recuerdas hechos ausentes del contexto. Las políticas del proveedor "
            "siguen siendo aplicables."
        )
        provider = "local-llama.cpp"
        prompt = f"""DIRECCIÓN DEL MOTOR DE RAZONAMIENTO:
{plan}

PREMISA:
{story['premise']}

MEMORIA APROBADA:
{memory_text}

CANON ESTRUCTURADO:
{canon}

CAPÍTULO ACTUAL:
{chapter_context}

CONTEXTO RECIENTE:
{history_text}

NUEVA INTERVENCIÓN:
{data.content}

Continúa la historia respetando el punto de vista y el control del usuario. Desarrolla escenas con detalle cuando corresponda."""
        answer = await call_narrator(narrative_system, prompt)
    except httpx.HTTPStatusError as e:
        raise HTTPException(503, f"El modelo local no está disponible o ha devuelto un error: HTTP {e.response.status_code}")
    except Exception as e:
        raise HTTPException(503, f"No se pudo generar localmente. Comprueba que ambos modelos están iniciados: {str(e)}")

    aid, ats = str(uuid.uuid4()), now()
    chapter_id = chapter["id"] if chapter else None
    with db() as c:
        c.execute("INSERT INTO messages(id,story_id,role,content,provider,created_at,chapter_id) VALUES(?,?,?,?,?,?,?)",
                  (user_id, story_id, "user", data.content, "user", ts, chapter_id))
        c.execute("INSERT INTO messages(id,story_id,role,content,provider,created_at,chapter_id) VALUES(?,?,?,?,?,?,?)",
                  (aid, story_id, "assistant", answer, provider, ats, chapter_id))
        c.execute("UPDATE stories SET updated_at=? WHERE id=?", (ats, story_id))

    # Memory suggestions are generated locally and remain proposals until user review.
    suggestions = []
    try:
        extraction = await call_orchestrator(
            "Extrae únicamente hechos nuevos y explícitos que merezcan recordarse. No infieras ni conviertas posibilidades en hechos. "
            "Devuelve SOLO JSON válido con esta forma: {\"memories\":[{\"category\":\"fact|character|relationship|event|preference\",\"content\":\"...\",\"importance\":1}]} . "
            "Si no hay recuerdos claros, devuelve {\"memories\":[]}. Nunca apruebes recuerdos.",
            f"INTERVENCIÓN DEL USUARIO:\n{data.content}\nRESPUESTA NARRATIVA:\n{answer}\nCANON EXISTENTE:\n{canon}")
        suggestions = parse_memory_suggestions(extraction)
    except Exception:
        # Narrative success must not be lost because the optional memory pass failed.
        suggestions = []
    created = []
    for item in suggestions:
        conflicts = detect_memory_conflicts(story_id, item["content"])
        mid, mts = str(uuid.uuid4()), now()
        with db() as c:
            c.execute("INSERT INTO memories(id,story_id,category,content,status,importance,source_message_id,created_at,updated_at,conflicts_with) VALUES(?,?,?,?,?,?,?,?,?,?)",
                      (mid, story_id, item["category"], item["content"], "proposed", item["importance"], aid, mts, mts, json.dumps(conflicts)))
        created.append({"id": mid, **item, "status": "proposed", "conflicts_with": conflicts})
    return {"user_message_id": user_id, "assistant_message_id": aid,
            "answer": answer, "provider": provider, "plan": plan,
            "chapter_id": chapter_id, "memories_used": mems,
            "memory_proposals": created}

@app.get("/api/stories/{story_id}/messages")
def get_messages(story_id: str):
    with db() as c:
        rows = c.execute("SELECT * FROM messages WHERE story_id=? ORDER BY created_at",
                         (story_id,)).fetchall()
    return [dict(r) for r in rows]

@app.get("/api/stories/{story_id}/memories")
def get_memories(story_id: str):
    with db() as c:
        rows = c.execute("SELECT * FROM memories WHERE story_id=? ORDER BY updated_at DESC",
                         (story_id,)).fetchall()
    return [dict(r) for r in rows]

@app.post("/api/stories/{story_id}/memories")
def add_memory(story_id: str, data: MemoryIn):
    if data.status not in {"proposed","approved","rejected","pinned"}:
        raise HTTPException(400, "Estado de memoria no válido")
    get_story(story_id)
    mid, ts = str(uuid.uuid4()), now()
    with db() as c:
        c.execute("INSERT INTO memories(id,story_id,category,content,status,importance,source_message_id,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?)",
                  (mid, story_id, data.category, data.content, data.status,
                   max(1,min(5,data.importance)), None, ts, ts))
    return {"id": mid, **data.model_dump()}

@app.patch("/api/memories/{memory_id}")
def patch_memory(memory_id: str, data: MemoryPatch):
    updates, vals = [], []
    for field in ("status","content","importance"):
        value = getattr(data, field)
        if value is not None:
            if field == "status" and value not in {"proposed","approved","rejected","pinned"}:
                raise HTTPException(400, "Estado no válido")
            if field == "content" and not value.strip():
                raise HTTPException(422, "El recuerdo no puede estar vacío")
            updates.append(f"{field}=?"); vals.append(value)
    if not updates: raise HTTPException(400, "No hay cambios")
    updates.append("updated_at=?"); vals.append(now()); vals.append(memory_id)
    with db() as c:
        cur = c.execute(f"UPDATE memories SET {','.join(updates)} WHERE id=?", vals)
        if cur.rowcount == 0: raise HTTPException(404, "Memoria no encontrada")
        row = c.execute("SELECT * FROM memories WHERE id=?", (memory_id,)).fetchone()
    return dict(row)


# --- Alpha 0.4: structured long-form narrative memory -----------------------
def get_narrative_canon(story_id: str) -> str:
    """Return a compact, deterministic canon snapshot for model context."""
    with db() as c:
        chars = c.execute("SELECT * FROM characters WHERE story_id=? AND status='active' ORDER BY name", (story_id,)).fetchall()
        rels = c.execute("""SELECT r.description, a.name AS a_name, b.name AS b_name
            FROM relationships r JOIN characters a ON a.id=r.character_a_id
            JOIN characters b ON b.id=r.character_b_id WHERE r.story_id=? ORDER BY a.name,b.name""", (story_id,)).fetchall()
        events = c.execute("SELECT * FROM timeline_events WHERE story_id=? ORDER BY importance DESC, created_at DESC LIMIT 20", (story_id,)).fetchall()
        chapters = c.execute("SELECT chapter_number,title,summary,status FROM chapters WHERE story_id=? AND summary!='' ORDER BY chapter_number DESC LIMIT 8", (story_id,)).fetchall()
    sections = []
    if chars:
        sections.append("PERSONAJES:\n" + "\n".join(
            f"- {x['name']}: {x['profile']} | Rasgos: {', '.join(json.loads(x['traits']))} | Objetivos: {x['goals']}" for x in chars))
    if rels:
        sections.append("RELACIONES:\n" + "\n".join(f"- {x['a_name']} ↔ {x['b_name']}: {x['description']}" for x in rels))
    if events:
        sections.append("CRONOLOGÍA (hechos registrados):\n" + "\n".join(
            f"- [{x['event_date'] or 'fecha no indicada'}; importancia {x['importance']}/5] {x['description']}" for x in events))
    if chapters:
        sections.append("RESÚMENES DE CAPÍTULOS ANTERIORES:\n" + "\n".join(
            f"- Capítulo {x['chapter_number']}, {x['title']} ({x['status']}): {x['summary']}" for x in reversed(chapters)))
    return "\n\n".join(sections) if sections else "(Aún no hay canon estructurado registrado)"

@app.get("/api/stories/{story_id}/canon")
def narrative_canon(story_id: str):
    get_story(story_id)
    return {"canon": get_narrative_canon(story_id)}

@app.get("/api/stories/{story_id}/characters")
def list_characters(story_id: str):
    get_story(story_id)
    with db() as c:
        rows = c.execute("SELECT * FROM characters WHERE story_id=? ORDER BY name", (story_id,)).fetchall()
    result=[]
    for row in rows:
        item=dict(row); item["traits"]=json.loads(item["traits"]); result.append(item)
    return result

@app.post("/api/stories/{story_id}/characters")
def create_character(story_id: str, data: CharacterIn):
    get_story(story_id)
    if not data.name.strip(): raise HTTPException(422, "El nombre no puede estar vacío")
    if data.status not in {"active", "inactive", "deceased", "unknown"}: raise HTTPException(422, "Estado de personaje no válido")
    cid, ts = str(uuid.uuid4()), now()
    try:
        with db() as c:
            c.execute("INSERT INTO characters VALUES(?,?,?,?,?,?,?,?,?)", (cid,story_id,data.name.strip(),data.profile,json.dumps(data.traits,ensure_ascii=False),data.goals,data.status,ts,ts))
    except sqlite3.IntegrityError:
        raise HTTPException(409, "Ya existe un personaje con ese nombre")
    return {"id":cid, **data.model_dump()}

@app.patch("/api/characters/{character_id}")
def update_character(character_id: str, data: CharacterPatch):
    changes=[]; values=[]
    for field in ("profile", "traits", "goals", "status"):
        value=getattr(data,field)
        if value is not None:
            if field == "status" and value not in {"active", "inactive", "deceased", "unknown"}: raise HTTPException(422,"Estado de personaje no válido")
            changes.append(f"{field}=?"); values.append(json.dumps(value,ensure_ascii=False) if field=="traits" else value)
    if not changes: raise HTTPException(400,"No hay cambios")
    changes.append("updated_at=?"); values.extend([now(),character_id])
    with db() as c:
        cur=c.execute(f"UPDATE characters SET {','.join(changes)} WHERE id=?",values)
        if cur.rowcount==0: raise HTTPException(404,"Personaje no encontrado")
        row=dict(c.execute("SELECT * FROM characters WHERE id=?",(character_id,)).fetchone())
    row["traits"]=json.loads(row["traits"]); return row

@app.post("/api/stories/{story_id}/relationships")
def create_relationship(story_id: str, character_a_id: str, character_b_id: str, description: str):
    get_story(story_id)
    if character_a_id == character_b_id or not description.strip(): raise HTTPException(422,"Relación no válida")
    rid,ts=str(uuid.uuid4()),now()
    with db() as c:
        ids={r[0] for r in c.execute("SELECT id FROM characters WHERE story_id=? AND id IN (?,?)",(story_id,character_a_id,character_b_id)).fetchall()}
        if ids != {character_a_id,character_b_id}: raise HTTPException(404,"Uno o ambos personajes no pertenecen a esta historia")
        try: c.execute("INSERT INTO relationships VALUES(?,?,?,?,?,?)",(rid,story_id,character_a_id,character_b_id,description.strip(),ts))
        except sqlite3.IntegrityError: raise HTTPException(409,"La relación ya está registrada")
    return {"id":rid,"character_a_id":character_a_id,"character_b_id":character_b_id,"description":description.strip()}

@app.get("/api/stories/{story_id}/chapters")
def list_chapters(story_id: str):
    get_story(story_id)
    with db() as c: rows=c.execute("SELECT * FROM chapters WHERE story_id=? ORDER BY chapter_number",(story_id,)).fetchall()
    return [dict(r) for r in rows]

@app.post("/api/stories/{story_id}/chapters")
def create_chapter(story_id: str, data: ChapterIn):
    get_story(story_id)
    cid,ts=str(uuid.uuid4()),now()
    try:
        with db() as c:
            c.execute("INSERT INTO chapters VALUES(?,?,?,?,?,?,?,?)",(cid,story_id,data.chapter_number,data.title.strip(),"","open",ts,ts))
            c.execute("UPDATE stories SET active_chapter_id=? WHERE id=?",(cid,story_id))
    except sqlite3.IntegrityError: raise HTTPException(409,"Ese número de capítulo ya existe")
    return {"id":cid,"story_id":story_id,**data.model_dump(),"summary":"","status":"open"}

@app.post("/api/chapters/{chapter_id}/summarize")
async def summarize_chapter(chapter_id: str, data: ChapterSummaryIn):
    with db() as c:
        chapter=c.execute("SELECT * FROM chapters WHERE id=?",(chapter_id,)).fetchone()
        if not chapter: raise HTTPException(404,"Capítulo no encontrado")
        messages=c.execute("SELECT role,content FROM messages WHERE story_id=? AND chapter_id=? ORDER BY created_at",(chapter["story_id"],chapter_id)).fetchall()
    if data.summary and data.summary.strip():
        summary=data.summary.strip()
    else:
        if not messages: raise HTTPException(409,"No hay mensajes para resumir")
        transcript="\n".join(f"{m['role'].upper()}: {m['content']}" for m in reversed(messages))
        try:
            summary=await call_orchestrator(
                "Resume hechos narrativos de forma fiel. No inventes, no completes huecos ni conviertas hipótesis en hechos. Conserva personajes, decisiones, consecuencias y cambios de relación. Devuelve solo el resumen.",
                f"Capítulo {chapter['chapter_number']}: {chapter['title']}\n\nTRANSCRIPCIÓN:\n{transcript}\n\nEscribe un resumen canónico conciso.")
        except Exception as e: raise HTTPException(503,f"No se pudo resumir con el modelo local: {str(e)}")
    ts=now()
    with db() as c:
        c.execute("UPDATE chapters SET summary=?,status='summarized',updated_at=? WHERE id=?",(summary,ts,chapter_id))
    return {"chapter_id":chapter_id,"summary":summary,"status":"summarized"}

@app.post("/api/stories/{story_id}/timeline")
def add_timeline_event(story_id: str, data: TimelineEventIn):
    get_story(story_id)
    eid,ts=str(uuid.uuid4()),now()
    with db() as c:
        if data.character_ids:
            found={r[0] for r in c.execute(f"SELECT id FROM characters WHERE story_id=? AND id IN ({','.join('?' for _ in data.character_ids)})",[story_id,*data.character_ids]).fetchall()}
            if found != set(data.character_ids): raise HTTPException(422,"Todos los personajes deben pertenecer a esta historia")
        c.execute("INSERT INTO timeline_events VALUES(?,?,?,?,?,?,?,?)",(eid,story_id,data.event_date,data.description.strip(),data.importance,json.dumps(data.character_ids),"manual",ts))
    return {"id":eid,**data.model_dump()}

@app.get("/api/stories/{story_id}/timeline")
def get_timeline(story_id: str):
    get_story(story_id)
    with db() as c: rows=c.execute("SELECT * FROM timeline_events WHERE story_id=? ORDER BY created_at",(story_id,)).fetchall()
    return [dict(r) for r in rows]
