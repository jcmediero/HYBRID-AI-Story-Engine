import app.main as main
from fastapi.testclient import TestClient


def setup_client(tmp_path, monkeypatch):
    monkeypatch.setattr(main, "DB_PATH", str(tmp_path / "test.db"))
    main.init_db()
    return TestClient(main.app)


def test_create_story_and_memory_validation(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    story = client.post("/api/stories", json={"title": "Mi historia", "premise": "Mundo"})
    assert story.status_code == 200
    sid = story.json()["id"]
    mem = client.post(f"/api/stories/{sid}/memories", json={"content": "La espada es azul", "status": "approved", "importance": 5})
    assert mem.status_code == 200
    assert client.get(f"/api/stories/{sid}/memories").json()[0]["content"] == "La espada es azul"
    assert client.post("/api/stories/no-existe/memories", json={"content": "x"}).status_code == 404
    assert client.post("/api/stories", json={"title": "   "}).status_code == 422


def test_turn_is_saved_once_after_success(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post("/api/stories", json={"title": "Test"}).json()["id"]
    prompts = []

    async def fake_orchestrator(system, prompt):
        prompts.append(prompt)
        return "Plan de escena"

    async def fake_narrator(system, prompt):
        prompts.append(prompt)
        return "Respuesta narrativa"

    monkeypatch.setattr(main, "call_orchestrator", fake_orchestrator)
    monkeypatch.setattr(main, "call_narrator", fake_narrator)
    response = client.post(f"/api/stories/{sid}/turn", json={"content": "Entro en la taberna"})
    assert response.status_code == 200
    messages = client.get(f"/api/stories/{sid}/messages").json()
    assert [m["role"] for m in messages] == ["user", "assistant"]
    assert prompts[0].count("Entro en la taberna") == 1
    assert prompts[1].count("Entro en la taberna") == 1


def test_failed_turn_does_not_leave_orphan_user_message(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post("/api/stories", json={"title": "Test"}).json()["id"]

    async def fail(system, prompt):
        raise RuntimeError("modelo apagado")

    monkeypatch.setattr(main, "call_orchestrator", fail)
    response = client.post(f"/api/stories/{sid}/turn", json={"content": "Intento narrativo"})
    assert response.status_code == 503
    assert client.get(f"/api/stories/{sid}/messages").json() == []


def test_local_endpoint_rejects_remote_hosts(monkeypatch):
    monkeypatch.setenv("MODEL_TEST_URL", "https://example.com")
    try:
        main.local_endpoint("MODEL_TEST_URL", "http://127.0.0.1:8081")
        assert False, "Remote endpoint should be rejected"
    except RuntimeError:
        pass


def test_local_endpoint_accepts_loopback(monkeypatch):
    monkeypatch.setenv("MODEL_TEST_URL", "http://127.0.0.1:8081")
    assert main.local_endpoint("MODEL_TEST_URL", "http://localhost") == "http://127.0.0.1:8081"


def test_structured_character_timeline_and_chapter_summary(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post("/api/stories", json={"title": "Saga"}).json()["id"]
    hero = client.post(f"/api/stories/{sid}/characters", json={
        "name": "Ayla", "profile": "Exploradora", "traits": ["valiente", "reservada"], "goals": "Encontrar a su hermano"
    })
    assert hero.status_code == 200
    cid = hero.json()["id"]
    event = client.post(f"/api/stories/{sid}/timeline", json={
        "event_date": "Día 1", "description": "Ayla encontró el mapa", "importance": 5, "character_ids": [cid]
    })
    assert event.status_code == 200
    chapter = client.post(f"/api/stories/{sid}/chapters", json={"chapter_number": 1, "title": "El mapa"})
    assert chapter.status_code == 200
    summary = client.post(f"/api/chapters/{chapter.json()['id']}/summarize", json={
        "summary": "Ayla encuentra un mapa que apunta al norte."
    })
    assert summary.status_code == 200
    canon = client.get(f"/api/stories/{sid}/canon").json()["canon"]
    assert "Ayla" in canon
    assert "Ayla encontró el mapa" in canon
    assert "Ayla encuentra un mapa" in canon


def test_character_and_chapter_validation(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post("/api/stories", json={"title": "Saga"}).json()["id"]
    assert client.post(f"/api/stories/{sid}/characters", json={"name": "Ayla"}).status_code == 200
    assert client.post(f"/api/stories/{sid}/characters", json={"name": "Ayla"}).status_code == 409
    assert client.post(f"/api/stories/{sid}/chapters", json={"chapter_number": 1, "title": "Inicio"}).status_code == 200
    assert client.post(f"/api/stories/{sid}/chapters", json={"chapter_number": 1, "title": "Duplicado"}).status_code == 409


def test_turn_includes_structured_canon_in_both_model_prompts(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post("/api/stories", json={"title": "Continuidad"}).json()["id"]
    client.post(f"/api/stories/{sid}/characters", json={"name": "Nara", "profile": "Nunca miente"})
    prompts = []

    async def fake_orchestrator(system, prompt):
        prompts.append(prompt)
        return "Plan coherente"

    async def fake_narrator(system, prompt):
        prompts.append(prompt)
        return "La escena continúa."

    monkeypatch.setattr(main, "call_orchestrator", fake_orchestrator)
    monkeypatch.setattr(main, "call_narrator", fake_narrator)
    response = client.post(f"/api/stories/{sid}/turn", json={"content": "Nara entra"})
    assert response.status_code == 200
    assert all("Nara" in prompt and "Nunca miente" in prompt for prompt in prompts)


def test_alpha_05_addsitive_migrations_and_active_chapter_assignment(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post('/api/stories', json={'title': 'Saga 0.5'}).json()['id']
    chapter = client.post(f'/api/stories/{sid}/chapters', json={'chapter_number': 1, 'title': 'Comienzo'}).json()
    selected = client.get(f'/api/stories/{sid}').json()
    assert selected['active_chapter_id'] == chapter['id']

    async def fake_orchestrator(system, prompt):
        if 'Extrae únicamente hechos nuevos' in system:
            return '{"memories": []}'
        return 'Plan de escena'

    async def fake_narrator(system, prompt):
        return 'La escena comienza.'

    monkeypatch.setattr(main, 'call_orchestrator', fake_orchestrator)
    monkeypatch.setattr(main, 'call_narrator', fake_narrator)
    result = client.post(f'/api/stories/{sid}/turn', json={'content': 'Abro la puerta.'})
    assert result.status_code == 200
    assert result.json()['chapter_id'] == chapter['id']
    messages = client.get(f'/api/stories/{sid}/messages').json()
    assert len(messages) == 2
    assert all(m['chapter_id'] == chapter['id'] for m in messages)


def test_alpha_05_memory_suggestions_are_proposals_and_flag_conflicts(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    sid = client.post('/api/stories', json={'title': 'Canon'}).json()['id']
    client.post(f'/api/stories/{sid}/memories', json={
        'category': 'fact', 'content': 'Ayla vive en la ciudad de Bruma',
        'status': 'approved', 'importance': 5
    })
    calls = {'n': 0}

    async def fake_orchestrator(system, prompt):
        calls['n'] += 1
        if 'Extrae únicamente hechos nuevos' in system:
            return '{"memories":[{"category":"fact","content":"Ayla murió en la ciudad de Bruma","importance":5}]}'
        return 'Plan coherente'

    async def fake_narrator(system, prompt):
        return 'La narración continúa.'

    monkeypatch.setattr(main, 'call_orchestrator', fake_orchestrator)
    monkeypatch.setattr(main, 'call_narrator', fake_narrator)
    result = client.post(f'/api/stories/{sid}/turn', json={'content': 'Ayla cae en combate.'})
    assert result.status_code == 200
    proposal = result.json()['memory_proposals'][0]
    assert proposal['status'] == 'proposed'
    assert proposal['conflicts_with']
    stored = client.get(f'/api/stories/{sid}/memories').json()
    pending = next(m for m in stored if m['id'] == proposal['id'])
    assert pending['status'] == 'proposed'
    approved = client.patch(f"/api/memories/{proposal['id']}", json={'status': 'approved'})
    assert approved.status_code == 200
    assert approved.json()['status'] == 'approved'


def test_alpha_05_active_chapter_cannot_cross_story_boundary(tmp_path, monkeypatch):
    client = setup_client(tmp_path, monkeypatch)
    first = client.post('/api/stories', json={'title': 'Una'}).json()['id']
    second = client.post('/api/stories', json={'title': 'Dos'}).json()['id']
    chapter = client.post(f'/api/stories/{first}/chapters', json={'chapter_number': 1, 'title': 'Capítulo'}).json()
    response = client.post(f'/api/stories/{second}/active-chapter', json={'chapter_id': chapter['id']})
    assert response.status_code == 404
