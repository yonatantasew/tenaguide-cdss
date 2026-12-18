import sys
from pathlib import Path

import httpx
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

from interop.dhis2_bridge import (  # noqa: E402
    IdempotentSyncStore,
    push_to_dhis2,
    transform_commcare_and_oppia_to_dhis2,
)


def test_transform_commcare_and_oppia_payload():
    forms = [
        {"form": {"module": "anc", "urgent_referral": True}},
        {"form": {"module": "anc", "urgent_referral": False}},
        {"form": {"module": "imci", "classification": "pneumonia"}},
        {"form": {"module": "ncd", "bp_screened": True}},
        {"form": {"module": "ncd", "bp_screened": True}},
    ]
    payload = transform_commcare_and_oppia_to_dhis2(
        org_unit="OU_ETH_OROMIA_01",
        period="202612",
        data_set="DS_HEW_MONTHLY",
        commcare_forms=forms,
        oppia_completions=14,
    )
    assert payload["orgUnit"] == "OU_ETH_OROMIA_01"
    assert payload["period"] == "202612"
    vals = {dv["dataElement"]: dv["value"] for dv in payload["dataValues"]}
    assert vals["DE_ANC_URGENT_REF"] == "1"
    assert vals["DE_IMCI_PNEUMONIA"] == "1"
    assert vals["DE_NCD_HTN_SCREEN"] == "2"
    assert vals["DE_HEW_OPP_COMP"] == "14"


@pytest.mark.asyncio
async def test_push_to_dhis2_is_idempotent(tmp_path):
    calls = 0

    def handler(request: httpx.Request) -> httpx.Response:
        nonlocal calls
        calls += 1
        assert request.url.path == "/api/dataValueSets"
        return httpx.Response(200, json={"status": "SUCCESS", "importCount": {"imported": 4}})

    store = IdempotentSyncStore(tmp_path / "sync.db")
    payload = transform_commcare_and_oppia_to_dhis2(
        org_unit="OU_ETH_AMHARA_02",
        period="202612",
        data_set="DS_HEW_MONTHLY",
        commcare_forms=[{"form": {"module": "anc", "urgent_referral": True}}],
        oppia_completions=5,
    )

    transport = httpx.MockTransport(handler)
    first = await push_to_dhis2(
        dhis2_base_url="https://dhis2.example.org",
        username="admin",
        password="secret",
        payload=payload,
        store=store,
        transport=transport,
    )
    assert first["status"] == "SUCCESS"
    assert calls == 1

    # Second identical push must be skipped locally without hitting DHIS2
    second = await push_to_dhis2(
        dhis2_base_url="https://dhis2.example.org",
        username="admin",
        password="secret",
        payload=payload,
        store=store,
        transport=transport,
    )
    assert second["status"] == "SKIPPED_DUPLICATE"
    assert calls == 1
    store.close()
