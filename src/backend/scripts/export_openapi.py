import json
from pathlib import Path

from app.main import create_app

destination = Path(__file__).resolve().parents[1] / "openapi.json"
destination.write_text(json.dumps(create_app().openapi(), indent=2) + "\n")
print(destination)
