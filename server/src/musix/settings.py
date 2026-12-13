"""Process configuration: one `Settings` object, read from `MUSIX_*` env vars.

The database is configured by ONE libpq DSN. The three drivers that talk to it
each want a different spelling of it, and deriving them here keeps a single
source of truth:

- SQLAlchemy async (the app): ``postgresql+asyncpg://``
- SQLAlchemy sync (Alembic): ``postgresql+psycopg://``. The Procrastinate schema
  is a multi-statement script that asyncpg's prepared statements reject.
- Procrastinate's ``PsycopgConnector(conninfo=...)``: the plain libpq form.
"""

from __future__ import annotations

import re
from pathlib import Path
from typing import Literal

from pydantic import SecretStr, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

_SCHEME = re.compile(r"^postgres(?:ql)?(?:\+[a-z0-9_]+)?://")


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="MUSIX_", env_file=".env", extra="ignore")

    database_url: str = "postgresql://musix:musix@localhost:18432/musix"
    qdrant_url: str = "http://localhost:18333"
    ml_url: str = "http://127.0.0.1:18002"  # the model host (ml/)
    # CLAP's own CPU host, so ingest needs no GPU (the GPU `ml` is optional); None = ml_url
    ml_clap_url: str | None = None
    # ml-sound, the sound analysis host (spec sound-engine §6); None = the sound engine is off
    ml_sound_url: str | None = None
    models_token: str | None = None  # MUSIX_MODELS_TOKEN: /api/v2/models for external RAG
    log_level: str = "INFO"
    otlp_endpoint: str | None = None
    secrets_dir: str = "/var/lib/musix/secrets"
    media_dir: str = "/mnt/data/musix-v2-media"
    upload_dir: str | None = None  # MUSIX_UPLOAD_DIR: defaults to media_dir
    max_tracks_per_account: int = 1000  # 0 = unlimited; owner/admin are exempt
    min_free_gb: int = 30
    public_base_url: str = "http://127.0.0.1:18080"
    rendition_budget_gb: int = 150
    library_roots: list[str] = ["/mnt/data/music"]  # the only folders /library/scan may walk
    llm_base_url: str | None = None  # OpenAI-compatible; the admin's instance setting wins
    llm_model: str | None = None
    llm_api_key: SecretStr | None = None  # a local server ignores it; SecretStr: never in a repr
    knowledge_langs: list[str] = ["ru"]  # the languages facts, vibe lines and bios are written in
    static_text_editor: Literal["off", "shadow", "apply"] = "off"
    proxy_url: str | None = None  # outbound knowledge sources only; internal traffic never
    weather_latlon: str = "55.7522,37.6156"  # instance fallback; users can choose another place

    @field_validator("database_url")
    @classmethod
    def _must_be_postgres(cls, v: str) -> str:
        if not _SCHEME.match(v):
            raise ValueError("database_url must be a postgresql:// DSN")
        return v

    @property
    def procrastinate_conninfo(self) -> str:
        return _SCHEME.sub("postgresql://", self.database_url, count=1)

    @property
    def sqlalchemy_async_url(self) -> str:
        return _SCHEME.sub("postgresql+asyncpg://", self.database_url, count=1)

    @property
    def sqlalchemy_sync_url(self) -> str:
        return _SCHEME.sub("postgresql+psycopg://", self.database_url, count=1)

    @property
    def managed_audio_dir(self) -> Path:
        return Path(self.upload_dir or self.media_dir)
