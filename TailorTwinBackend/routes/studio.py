from fastapi import APIRouter, HTTPException, Header
from typing import Optional
import time

from firebase_config import db
from models import FabricInventoryPayload, OrderStatusUpdateRequest

router = APIRouter(prefix="/studio", tags=["Tailor Studio"])


def _verify_tailor_access(tailor_id: str, x_tailor_id: Optional[str]):
    if x_tailor_id and x_tailor_id != tailor_id:
        raise HTTPException(status_code=403, detail="Unauthorized access to another tailor's studio")


@router.get("/summary/{tailor_id}")
def get_studio_summary(tailor_id: str, x_tailor_id: Optional[str] = Header(default=None)):
    _verify_tailor_access(tailor_id, x_tailor_id)
    try:
        customers = list(db.collection("customers").where("ownerId", "==", tailor_id).stream())
        orders_snap = list(db.collection("orders").where("ownerId", "==", tailor_id).stream())
        inventory_snap = list(db.collection("inventory").where("tailorId", "==", tailor_id).stream())

        orders = [doc.to_dict() for doc in orders_snap]
        active = [o for o in orders if str(o.get("status", "")).lower() != "cancelled"]

        total_revenue = sum(float(o.get("totalAmount", 0) or 0) for o in active)
        received = sum(float(o.get("advanceAmount", 0) or 0) for o in active)
        pending = sum(float(o.get("remainingAmount", 0) or 0) for o in active)

        low_stock = 0
        for inv in inventory_snap:
            d = inv.to_dict()
            if float(d.get("availableQuantity", 0) or 0) <= float(d.get("lowStockThreshold", 3) or 3):
                low_stock += 1

        return {
            "status": "success",
            "tailor_id": tailor_id,
            "total_customers": len(customers),
            "total_orders": len(orders),
            "delivered_orders": sum(1 for o in orders if str(o.get("status", "")).lower() == "delivered"),
            "ready_orders": sum(1 for o in orders if "ready" in str(o.get("status", "")).lower()),
            "total_revenue": round(total_revenue, 2),
            "received_amount": round(received, 2),
            "pending_amount": round(pending, 2),
            "low_stock_count": low_stock,
        }
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to compute studio summary: {str(e)}")


@router.get("/inventory/{tailor_id}")
def list_studio_inventory(tailor_id: str, x_tailor_id: Optional[str] = Header(default=None)):
    _verify_tailor_access(tailor_id, x_tailor_id)
    try:
        items = [
            doc.to_dict()
            for doc in db.collection("inventory").where("tailorId", "==", tailor_id).stream()
        ]
        return {"status": "success", "items": items}
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to fetch inventory: {str(e)}")


@router.post("/inventory")
def upsert_studio_inventory(payload: FabricInventoryPayload, x_tailor_id: Optional[str] = Header(default=None)):
    _verify_tailor_access(payload.tailor_id, x_tailor_id)
    try:
        ref = db.collection("inventory").document()
        now = int(time.time() * 1000)
        doc_data = {
            "fabricId": ref.id,
            "tailorId": payload.tailor_id,
            "ownerId": payload.tailor_id,
            "itemCategory": "Fabric",
            "fabricName": payload.fabric_name,
            "fabricType": payload.fabric_type,
            "color": payload.color,
            "shade": payload.shade,
            "material": payload.material,
            "pricePerMetre": payload.price_per_metre,
            "availableQuantity": payload.available_quantity,
            "lowStockThreshold": payload.low_stock_threshold,
            "supplier": payload.supplier,
            "updatedAt": now,
        }
        ref.set(doc_data)
        return {"status": "success", "item": doc_data}
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to save inventory: {str(e)}")


@router.post("/orders/{order_id}/status")
def update_studio_order_status(
    order_id: str,
    payload: OrderStatusUpdateRequest,
    x_tailor_id: Optional[str] = Header(default=None),
):
    _verify_tailor_access(payload.tailor_id, x_tailor_id)
    try:
        ref = db.collection("orders").document(order_id)
        snap = ref.get()
        if not snap.exists:
            raise HTTPException(status_code=404, detail="Order not found")
        existing = snap.to_dict()
        if existing.get("ownerId") != payload.tailor_id and existing.get("tailorId") != payload.tailor_id:
            raise HTTPException(status_code=403, detail="Unauthorized order access")

        updates = {
            "status": payload.status,
            "updatedAt": int(time.time() * 1000),
        }
        if payload.delivery_status:
            updates["deliveryStatus"] = payload.delivery_status
        if payload.notes:
            updates["deliveryNotes"] = payload.notes
        ref.update(updates)
        return {"status": "success", "order_id": order_id, "updated": updates}
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to update order status: {str(e)}")


@router.get("/reports/{tailor_id}")
def get_studio_reports(tailor_id: str, x_tailor_id: Optional[str] = Header(default=None)):
    _verify_tailor_access(tailor_id, x_tailor_id)
    try:
        orders = [
            doc.to_dict()
            for doc in db.collection("orders").where("ownerId", "==", tailor_id).stream()
        ]
        garment_counts = {}
        for o in orders:
            g = o.get("garmentType", "Custom")
            garment_counts[g] = garment_counts.get(g, 0) + 1
        return {
            "status": "success",
            "total_orders": len(orders),
            "garment_breakdown": garment_counts,
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to build reports: {str(e)}")
