from datetime import datetime, timedelta, timezone
from urllib.parse import urlencode

import httpx
from fastapi import APIRouter
from fastapi.responses import JSONResponse, RedirectResponse
from sqlalchemy import select

from backend.app import models
from backend.app.config import get_settings
from backend.app.database import AsyncSessionLocal

router = APIRouter()
settings = get_settings()

AUTH_URL = "https://api.upstox.com/v2/login/authorization/dialog"
TOKEN_URL = "https://api.upstox.com/v2/login/authorization/token"


@router.get("/login")
async def login():
    if not settings.upstox_client_id:
        return JSONResponse(
            {"error": "UPSTOX_CLIENT_ID .env mein set nahi hai."},
            status_code=400,
        )
    q = urlencode({
        "response_type": "code",
        "client_id": settings.upstox_client_id,
        "redirect_uri": settings.upstox_redirect_uri,
    })
    return RedirectResponse(f"{AUTH_URL}?{q}")


@router.get("/callback")
async def callback(code: str = ""):
    if not code:
        return JSONResponse({"error": "code missing"}, status_code=400)
    async with httpx.AsyncClient(timeout=20) as c:
        r = await c.post(
            TOKEN_URL,
            data={
                "code": code,
                "client_id": settings.upstox_client_id,
                "client_secret": settings.upstox_client_secret,
                "redirect_uri": settings.upstox_redirect_uri,
                "grant_type": "authorization_code",
            },
            headers={
                "Content-Type": "application/x-www-form-urlencoded",
                "Accept": "application/json",
            },
        )
    if r.status_code != 200:
        return JSONResponse(
            {"error": "Upstox token error", "detail": r.text[:300]},
            status_code=400,
        )
    token = r.json().get("access_token")
    if not token:
        return JSONResponse({"error": "No access token"}, status_code=400)

    # Upstox token agle din subah ~3:30 AM IST tak valid rehta hai.
    expires = datetime.now(timezone.utc) + timedelta(hours=18)
    async with AsyncSessionLocal() as db:
        row = (await db.execute(select(models.UpstoxToken))).scalars().first()
        if row:
            row.access_token = token
            row.expires_at = expires
        else:
            db.add(models.UpstoxToken(access_token=token, expires_at=expires))
        await db.commit()

    from backend.app.market.feed_manager import get_feed_manager
    get_feed_manager().set_access_token(token)
    return RedirectResponse("/?auth=success")


@router.get("/status")
async def auth_status():
    async with AsyncSessionLocal() as db:
        t = (await db.execute(select(models.UpstoxToken))).scalars().first()
    if t and t.expires_at:
        exp = t.expires_at
        if exp.tzinfo is None:
            exp = exp.replace(tzinfo=timezone.utc)
        if exp > datetime.now(timezone.utc):
            return {"authenticated": True, "expires_at": exp.isoformat()}
    return {"authenticated": False}
