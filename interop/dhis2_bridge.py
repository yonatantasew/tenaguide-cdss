"""eCHIS (CommCare) & OppiaMobile -> DHIS2 Web API (/api/dataValueSets) bridge.

Demonstrates OpenHIE/OpenHIM-style aggregate reporting with SQLite idempotency
so flaky rural connectivity never creates duplicate DHIS2 submissions.
"""

from __future__ import annotations

import hashlib
import json
import sqlite3
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import httpx


@dataclass(frozen=True)
class DataElementMap:
    anc_urgent_referrals: str = "DE_ANC_URGENT_REF"
    imci_pneumonia_cases: str = "DE_IMCI_PNEUMONIA"
    ncd_hypertension_screened: str = "DE_NCD_HTN_SCREEN"
    hew_modules_completed: str = "DE_HEW_OPP_COMP"


def transform_commcare_and_oppia_to_dhis2(
    *,
    org_unit: str,
    period: str,
    data_set: str,
    commcare_forms: list[dict[str, Any]],
    oppia_completions: int = 0,
    mapping: DataElementMap = DataElementMap(),
) -> dict[str, Any]:
    """Aggregate CommCare/eCHIS form submissions + OppiaMobile completions into a DHIS2 dataValueSet."""
    anc_urgent = 0
    imci_pneumonia = 0
    ncd_htn = 0

    for form in commcare_forms:
        form_data = form.get("form", form)
        module = str(form_data.get("module", "")).lower()
        if module == "anc" and form_data.get("urgent_referral") is True:
            anc_urgent += 1
        elif module == "imci" and form_data.get("classification") == "pneumonia":
            imci_pneumonia += 1
        elif module == "ncd" and form_data.get("bp_screened") is True:
            ncd_htn += 1

    data_values = [
        {"dataElement": mapping.anc_urgent_referrals, "period": period, "orgUnit": org_unit, "value": str(anc_urgent)},
        {"dataElement": mapping.imci_pneumonia_cases, "period": period, "orgUnit": org_unit, "value": str(imci_pneumonia)},
        {"dataElement": mapping.ncd_hypertension_screened, "period": period, "orgUnit": org_unit, "value": str(ncd_htn)},
        {"dataElement": mapping.hew_modules_completed, "period": period, "orgUnit": org_unit, "value": str(oppia_completions)},
    ]

    return {
        "dataSet": data_set,
        "period": period,
        "orgUnit": org_unit,
        "dataValues": data_values,
    }


def compute_payload_hash(payload: dict[str, Any]) -> str:
    canonical = json.dumps(payload, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


class IdempotentSyncStore:
    """Tracks synced DHIS2 batches in SQLite to prevent duplicate submissions."""

    def __init__(self, db_path: Path | str) -> None:
        self.conn = sqlite3.connect(str(db_path))
        self.conn.execute(
            """
            CREATE TABLE IF NOT EXISTS dhis2_sync_log (
                payload_hash TEXT PRIMARY KEY,
                org_unit TEXT NOT NULL,
                period TEXT NOT NULL,
                status TEXT NOT NULL,
                synced_at TEXT DEFAULT CURRENT_TIMESTAMP
            )
            """
        )
        self.conn.commit()

    def already_synced(self, payload_hash: str) -> bool:
        cur = self.conn.execute(
            "SELECT 1 FROM dhis2_sync_log WHERE payload_hash = ? AND status = 'IMPORTED'",
            (payload_hash,),
        )
        return cur.fetchone() is not None

    def record(self, payload_hash: str, org_unit: str, period: str, status: str) -> None:
        self.conn.execute(
            """
            INSERT OR REPLACE INTO dhis2_sync_log (payload_hash, org_unit, period, status)
            VALUES (?, ?, ?, ?)
            """,
            (payload_hash, org_unit, period, status),
        )
        self.conn.commit()

    def close(self) -> None:
        self.conn.close()


async def push_to_dhis2(
    *,
    dhis2_base_url: str,
    username: str,
    password: str,
    payload: dict[str, Any],
    store: IdempotentSyncStore,
    transport: httpx.AsyncBaseTransport | None = None,
) -> dict[str, Any]:
    """Push dataValueSet to DHIS2 /api/dataValueSets with idempotency check."""
    p_hash = compute_payload_hash(payload)
    if store.already_synced(p_hash):
        return {"status": "SKIPPED_DUPLICATE", "payload_hash": p_hash}

    url = f"{dhis2_base_url.rstrip('/')}/api/dataValueSets"
    async with httpx.AsyncClient(
        auth=(username, password),
        timeout=15.0,
        transport=transport,
    ) as client:
        resp = await client.post(url, json=payload)
        resp.raise_for_status()
        body = resp.json()
        import_status = body.get("status", "IMPORTED")
        store.record(p_hash, payload["orgUnit"], payload["period"], "IMPORTED" if import_status in ("SUCCESS", "OK", "IMPORTED") else import_status)
        return {"status": import_status, "payload_hash": p_hash, "dhis2_response": body}
