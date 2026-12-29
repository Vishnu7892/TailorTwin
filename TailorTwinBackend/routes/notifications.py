from __future__ import annotations

from typing import Dict
from fastapi import APIRouter, HTTPException
from pydantic import BaseModel

router = APIRouter(prefix="/notifications", tags=["Notifications"])


class PushNotificationRequest(BaseModel):
    target_uid: str
    title: str
    body: str
    data: Dict[str, str] = {}


@router.post("/send")
def send_fcm_notification(payload: PushNotificationRequest):
    try:
        from firebase_admin import messaging
        from firebase_config import db
    except Exception as e:
        raise HTTPException(
            status_code=503,
            detail=f"Firebase Admin service credentials not configured for background FCM push: {str(e)}",
        )

    user_doc = db.collection("users").document(payload.target_uid).get()
    if not user_doc.exists:
        raise HTTPException(status_code=404, detail="Target user not found")

    data = user_doc.to_dict() or {}
    tokens = list(dict.fromkeys([t for t in (data.get("fcmTokens") or []) if t] + ([data.get("fcmToken")] if data.get("fcmToken") else [])))
    if not tokens:
        return {"status": "skipped", "reason": "No registered FCM device tokens for target user"}

    sent = 0
    for tok in tokens:
        msg = messaging.Message(
            notification=messaging.Notification(title=payload.title, body=payload.body),
            data=payload.data,
            token=tok,
        )
        try:
            messaging.send(msg)
            sent += 1
        except Exception:
            pass
    return {"status": "sent", "delivered_tokens": sent, "total_tokens": len(tokens)}
