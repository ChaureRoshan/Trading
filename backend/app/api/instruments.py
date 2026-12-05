from fastapi import APIRouter, Query, Depends
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select
import httpx, csv, io, gzip
from backend.app.database import get_db
from backend.app import models

router = APIRouter()

MASTER_URL = (
    "https://assets.upstox.com/market-quote/"
    "instruments/exchange/NSE.csv.gz"
)
_cache: list = []

async def _load():
    global _cache
    if _cache:
        return _cache
    async with httpx.AsyncClient(follow_redirects=True) as c:
        resp = await c.get(MASTER_URL)
        resp.raise_for_status()
    content = gzip.decompress(resp.content).decode("utf-8")
    _cache = list(csv.DictReader(io.StringIO(content)))
    return _cache

@router.get("/search")
async def search(q: str = Query("", min_length=1)):
    instruments = await _load()
    qu = q.upper()
    results = [
        {
            "instrument_key":  r.get("instrument_key", ""),
            "trading_symbol":  r.get("tradingsymbol", ""),
            "name":            r.get("name", ""),
            "exchange":        r.get("exchange", ""),
            "instrument_type": r.get("instrument_type", ""),
        }
        for r in instruments
        if qu in r.get("tradingsymbol", "").upper()
        or qu in r.get("name", "").upper()
    ]
    return results[:50]

@router.get("/watchlist")
async def get_watchlist(db: AsyncSession = Depends(get_db)):
    result = await db.execute(select(models.Watchlist))
    wl = result.scalars().first()
    if not wl:
        return {"id": None, "name": "Default", "instruments": []}
    return {
        "id": wl.id,
        "name": wl.name,
        "instruments": wl.instruments or [],
    }

@router.post("/watchlist")
async def save_watchlist(body: dict, db: AsyncSession = Depends(get_db)):
    items = body.get("instruments", [])
    result = await db.execute(select(models.Watchlist))
    wl = result.scalars().first()
    if wl:
        wl.instruments = items
        wl.name = body.get("name", wl.name)
    else:
        wl = models.Watchlist(
            name=body.get("name", "Default"),
            instruments=items,
        )
        db.add(wl)
    await db.commit()
    from backend.app.market.feed_manager import get_feed_manager
    keys = [
        i["instrument_key"] for i in items
        if isinstance(i, dict) and i.get("instrument_key")
    ]
    get_feed_manager().subscribe(keys)
    return {"status": "saved", "count": len(keys)}
