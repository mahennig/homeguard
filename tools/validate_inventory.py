#!/usr/bin/env python3
"""Validate homeguard inventory files against config/inventory.schema.json.

Usage: python tools/validate_inventory.py [inventory.yaml ...]
Requires: pip install jsonschema pyyaml
"""
import json
import pathlib
import sys

import yaml
from jsonschema import Draft202012Validator

ROOT = pathlib.Path(__file__).resolve().parent.parent
SCHEMA = ROOT / "config" / "inventory.schema.json"


def main(paths: list[str]) -> int:
    schema = json.loads(SCHEMA.read_text(encoding="utf-8"))
    Draft202012Validator.check_schema(schema)
    validator = Draft202012Validator(schema)
    failed = False
    for path in paths or [str(ROOT / "config" / "inventory.example.yaml")]:
        data = yaml.safe_load(pathlib.Path(path).read_text(encoding="utf-8"))
        canaries = data.get("canaries") or {}
        if "last_tested" in canaries:  # YAML parses dates; schema expects a string
            canaries["last_tested"] = str(canaries["last_tested"])
        errors = sorted(validator.iter_errors(data), key=lambda e: list(e.path))
        for err in errors:
            location = "/".join(map(str, err.path)) or "<root>"
            print(f"{path}: {location}: {err.message}")
        failed |= bool(errors)
        if not errors:
            print(f"{path}: OK")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
