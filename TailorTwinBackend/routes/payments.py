from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, Field
import hashlib
import hmac
import os
import requests

router = APIRouter(prefix="/payments", tags=["Payments"])


class CreatePaymentOrderRequest(BaseModel):
    order_id: str
    amount_inr: float = Field(gt=0)
    currency: str = "INR"
    customer_email: str = ""


class VerifyPaymentRequest(BaseModel):
    order_id: str
    razorpay_order_id: str
    razorpay_payment_id: str
    razorpay_signature: str


class RefundRequest(BaseModel):
    order_id: str
    payment_id: str
    amount_inr: float = Field(gt=0)
    reason: str = "Customer requested refund"


def _razorpay_credentials():
    key_id = os.environ.get("RAZORPAY_KEY_ID", "").strip()
    key_secret = os.environ.get("RAZORPAY_KEY_SECRET", "").strip()
    if not key_id or not key_secret:
        raise HTTPException(
            status_code=503,
            detail="Razorpay merchant credentials (RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET) are not configured on backend."
        )
    return key_id, key_secret


@router.post("/create-order")
def create_razorpay_order(payload: CreatePaymentOrderRequest):
    key_id, key_secret = _razorpay_credentials()
    amount_paise = int(round(payload.amount_inr * 100))
    resp = requests.post(
        "https://api.razorpay.com/v1/orders",
        auth=(key_id, key_secret),
        json={
            "amount": amount_paise,
            "currency": payload.currency,
            "receipt": payload.order_id[:40],
            "payment_capture": 1,
        },
        timeout=15,
    )
    if resp.status_code >= 400:
        raise HTTPException(status_code=resp.status_code, detail=resp.text)
    data = resp.json()
    return {
        "status": "created",
        "key_id": key_id,
        "razorpay_order_id": data.get("id"),
        "amount_paise": data.get("amount"),
        "currency": data.get("currency", payload.currency),
    }


@router.post("/verify")
def verify_razorpay_payment(payload: VerifyPaymentRequest):
    _, key_secret = _razorpay_credentials()
    msg = f"{payload.razorpay_order_id}|{payload.razorpay_payment_id}".encode("utf-8")
    expected = hmac.new(key_secret.encode("utf-8"), msg, hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, payload.razorpay_signature):
        raise HTTPException(status_code=400, detail="Invalid Razorpay payment signature")
    return {
        "status": "verified",
        "verified": True,
        "order_id": payload.order_id,
        "transaction_id": payload.razorpay_payment_id,
    }


@router.post("/refund")
def initiate_razorpay_refund(payload: RefundRequest):
    key_id, key_secret = _razorpay_credentials()
    amount_paise = int(round(payload.amount_inr * 100))
    resp = requests.post(
        f"https://api.razorpay.com/v1/payments/{payload.payment_id}/refund",
        auth=(key_id, key_secret),
        json={"amount": amount_paise, "notes": {"order_id": payload.order_id, "reason": payload.reason}},
        timeout=15,
    )
    if resp.status_code >= 400:
        raise HTTPException(status_code=resp.status_code, detail=resp.text)
    data = resp.json()
    return {
        "status": "refund_initiated",
        "refund_id": data.get("id", ""),
        "amount_paise": data.get("amount", amount_paise),
    }
