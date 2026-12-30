"""Use the same list for CE generation, release filtering and world upgrades."""
import json
from pathlib import Path

MIGRATIONS = Path(__file__).resolve().parents[1] / "plugin/src/main/resources/data/retired_blocks.json"
RETIRED = frozenset("botania:" + name
                    for names in json.loads(MIGRATIONS.read_text(encoding="utf-8")).values()
                    for name in names)


def is_removed_block(item_id: str) -> bool:
    return item_id in RETIRED
