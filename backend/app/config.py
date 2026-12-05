from pydantic_settings import BaseSettings
from functools import lru_cache

class Settings(BaseSettings):
    upstox_client_id: str = ""
    upstox_client_secret: str = ""
    upstox_redirect_uri: str = "http://127.0.0.1:8000/auth/callback"
    fcm_vapid_public_key: str = ""
    fcm_vapid_private_key: str = ""
    secret_key: str = "change_me"
    database_url: str = "sqlite+aiosqlite:///./data/chaure.db"
    log_level: str = "INFO"
    environment: str = "development"
    default_virtual_capital: float = 100000.0

    class Config:
        env_file = ".env"
        env_file_encoding = "utf-8"
        extra = "ignore"

@lru_cache()
def get_settings() -> Settings:
    return Settings()
