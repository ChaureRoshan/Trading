from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select
import json, logging
from backend.app.database import get_db, AsyncSessionLocal
from backend.app.config import get_settings
from backend.app import models

router = APIRouter()
settings = get_settings()
logger = logging.getLogger("chaure.notify")

@router.get("/vapid-public-key")
async def vapid_key():
    return {"public_key": settings.fcm_vapid_public_key}

@router.post("/subscribe")
async def subscribe(body: dict, db: AsyncSession = Depends(get_db)):
    endpoint = body.get("endpoint")
    if not endpoint:
        raise HTTPException(status_code=400, detail="endpoint required")
    keys = body.get("keys", {})
    existing = (await db.execute(
        select(models.PushSubscription).where(
            models.PushSubscription.endpoint == endpoint
        )
    )).scalars().first()
    if not existing:
        db.add(models.PushSubscription(
            endpoint=endpoint,
            p256dh=keys.get("p256dh", ""),
            auth=keys.get("auth", ""),
        ))
        await db.commit()
    return {"status": "subscribed"}

@router.delete("/unsubscribe")
async def unsubscribe(body: dict, db: AsyncSession = Depends(get_db)):
    sub = (await db.execute(
        select(models.PushSubscription).where(
            models.PushSubscription.endpoint == body.get("endpoint")
        )
    )).scalars().first()
    if sub:
        await db.delete(sub)
        await db.commit()
    return {"status": "unsubscribed"}

async def send_push_notification(payload: dict):
    if not settings.fcm_vapid_private_key:
        return
    try:
        from pywebpush import webpush
    except ImportError:
        logger.warning("pywebpush not installed.")
        return
    async with AsyncSessionLocal() as db:
        subs = (await db.execute(
            select(models.PushSubscription)
        )).scalars().all()
        info = [
            {
                "endpoint": s.endpoint,
                "keys": {"p256dh": s.p256dh, "auth": s.auth},
            }
            for s in subs
        ]
    for sub in info:
        try:
            webpush(
                subscription_info=sub,
                data=json.dumps(payload),
                vapid_private_key=settings.fcm_vapid_private_key,
                vapid_claims={"sub": "mailto:chaure@trading.local"},
            )
        except Exception as e:
            logger.debug("Push failed: %s", e)
