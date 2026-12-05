from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from typing import List
import asyncio, json, logging
from backend.app.market.feed_manager import get_feed_manager

router = APIRouter()
logger = logging.getLogger("chaure.ws")

_clients: List[WebSocket] = []
_registered = False

async def _broadcast(message: dict):
    text = json.dumps(message)
    dead = []
    for c in _clients:
        try:
            await c.send_text(text)
        except Exception:
            dead.append(c)
    for d in dead:
        if d in _clients:
            _clients.remove(d)

async def _on_tick(tick):
    await _broadcast({"type": "tick", "data": tick})

async def _on_signal(signal):
    await _broadcast({"type": "signal", "data": signal})
    from backend.app.api.notifications import send_push_notification
    await send_push_notification(signal)
    from backend.app.database import AsyncSessionLocal
    from backend.app import models
    async with AsyncSessionLocal() as db:
        db.add(models.Signal(
            instrument_key=signal["instrument_key"],
            instrument_name=signal.get("instrument_name"),
            strategy_name=signal.get("strategy_name"),
            timeframe=signal["timeframe"],
            signal_type=signal["signal_type"],
            signal_kind=signal["signal_kind"],
            price=signal["price"],
            fast_ma_value=signal.get("fast_ma_value"),
            slow_ma_value=signal.get("slow_ma_value"),
        ))
        await db.commit()

def register_callbacks():
    global _registered
    if _registered:
        return
    feed = get_feed_manager()
    feed.add_tick_callback(_on_tick)
    feed.add_signal_callback(_on_signal)
    _registered = True

@router.websocket("/live")
async def live_feed(websocket: WebSocket):
    await websocket.accept()
    _clients.append(websocket)
    register_callbacks()
    feed = get_feed_manager()
    try:
        while True:
            await websocket.send_text(json.dumps({
                "type": "status",
                "data": feed.get_status(),
            }))
            await asyncio.sleep(5)
    except WebSocketDisconnect:
        pass
    except Exception as e:
        logger.debug("WS error: %s", e)
    finally:
        if websocket in _clients:
            _clients.remove(websocket)
