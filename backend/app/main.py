import asyncio
import logging
import os
from contextlib import asynccontextmanager
from datetime import datetime, timezone

from fastapi import FastAPI
from fastapi.responses import FileResponse, JSONResponse
from fastapi.staticfiles import StaticFiles
from sqlalchemy import select

from backend.app import models
from backend.app.config import get_settings
from backend.app.database import AsyncSessionLocal, init_db
from backend.app.api import (
    auth, instruments, signals, strategies, paper_trading,
    backtest, notifications, ws_feed, market,
)
from backend.app.market.feed_manager import get_feed_manager

settings = get_settings()
logging.basicConfig(
    level=settings.log_level,
    format="%(asctime)s %(levelname)s %(name)s: %(message)s",
)
logger = logging.getLogger("chaure")

_feed_task = None
_sent_keys = set()


async def _valid_token():
    async with AsyncSessionLocal() as db:
        t = (await db.execute(select(models.UpstoxToken))).scalars().first()
    if not t or not t.expires_at:
        return None
    exp = t.expires_at
    if exp.tzinfo is None:
        exp = exp.replace(tzinfo=timezone.utc)
    return t.access_token if exp > datetime.now(timezone.utc) else None


async def _watchlist_keys():
    async with AsyncSessionLocal() as db:
        wl = (await db.execute(select(models.Watchlist))).scalars().first()
    if not wl or not wl.instruments:
        return []
    return [
        i["instrument_key"] for i in wl.instruments
        if isinstance(i, dict) and i.get("instrument_key")
    ]


async def feed_supervisor():
    global _feed_task, _sent_keys
    feed = get_feed_manager()
    while True:
        try:
            token = await _valid_token()
            keys = await _watchlist_keys()
            running = _feed_task is not None and not _feed_task.done()

            if token and keys and not running:
                feed.set_access_token(token)
                feed.subscribe(keys)
                _sent_keys = set(keys)
                logger.info("Feed start: %d instruments", len(keys))
                _feed_task = asyncio.create_task(feed.start())

            elif running and not token:
                logger.warning("Upstox token expire. Feed band. Dobara login karein.")
                await feed.stop()
                _feed_task.cancel()
                _feed_task = None

            elif running and keys and not set(keys) <= _sent_keys:
                feed.subscribe(keys)
                try:
                    await feed._send_subscription()
                    _sent_keys = set(keys)
                    logger.info("Watchlist update subscribe: %d", len(keys))
                except Exception as e:
                    logger.warning("Resubscribe failed: %s", e)
        except Exception as e:
            logger.warning("Supervisor error: %s", e)
        await asyncio.sleep(15)


@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info("CHAURE TRADING INTELLIGENCE starting...")
    os.makedirs("data", exist_ok=True)
    await init_db()
    ws_feed.register_callbacks()
    try:
        loaded = await strategies.reload_strategies()
        logger.info("Active strategies: %d", len(loaded))
    except Exception as e:
        logger.warning("Strategy load failed: %s", e)
    sup = asyncio.create_task(feed_supervisor())
    logger.info("Ready: http://127.0.0.1:8000")
    yield
    sup.cancel()
    try:
        await get_feed_manager().stop()
    except Exception:
        pass
    logger.info("Shutdown.")


app = FastAPI(title="Chaure Trading Intelligence", version="1.0.0", lifespan=lifespan)

app.include_router(auth.router, prefix="/auth", tags=["Auth"])
app.include_router(instruments.router, prefix="/api/instruments", tags=["Instruments"])
app.include_router(signals.router, prefix="/api/signals", tags=["Signals"])
app.include_router(strategies.router, prefix="/api/strategies", tags=["Strategies"])
app.include_router(paper_trading.router, prefix="/api/paper", tags=["Paper"])
app.include_router(backtest.router, prefix="/api/backtest", tags=["Backtest"])
app.include_router(market.router, prefix="/api/market", tags=["Market"])
app.include_router(notifications.router, prefix="/api/notify", tags=["Notify"])
app.include_router(ws_feed.router, prefix="/ws", tags=["WebSocket"])


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "app": "Chaure Trading Intelligence",
        "feed": get_feed_manager().get_status(),
    }


@app.get("/sw.js", include_in_schema=False)
async def service_worker():
    return FileResponse(
        "frontend/sw.js",
        media_type="application/javascript",
        headers={"Cache-Control": "no-cache", "Service-Worker-Allowed": "/"},
    )


if os.path.isdir("frontend"):
    app.mount("/static", StaticFiles(directory="frontend"), name="static")


@app.get("/{full_path:path}", include_in_schema=False)
async def serve_spa(full_path: str):
    if full_path.startswith(("api/", "auth/", "ws/")):
        return JSONResponse({"detail": "Not found"}, status_code=404)
    if os.path.exists("frontend/index.html"):
        return FileResponse("frontend/index.html")
    return JSONResponse({"detail": "Frontend missing"}, status_code=404)
