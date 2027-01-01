"""Validate ARC's translated resource contract before building the pilot."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path("app/src/main/res")

def read(locale):
    entries = ET.parse(root / locale / "arc_locale.xml").getroot()
    result = {entry.attrib["name"]: entry.text for entry in entries}
    assert len(result) == len(entries), f"Duplicate resource keys in {locale}"
    assert all(result.values()), f"Empty resource in {locale}"
    return result

en = read("values")
locales = ["values-es", "values-fr", "values-de", "values-it", "values-pt-rBR"]
format_args = lambda value: sorted(re.findall(r"%\d+\$[ds]|%%", value))
for locale in locales:
    translated = read(locale)
    assert en.keys() == translated.keys(), f"{locale}: resource keys differ"
    assert all(format_args(en[key]) == format_args(translated[key]) for key in en), f"{locale}: formatting mismatch"
for path in Path("app/src/main/java/eu/kanade/tachiyomi/ui/inkshelf/shell").rglob("*.kt"):
    for key in re.findall(r"R\.string\.(arc_l10n_\w+)", path.read_text()):
        assert key in en, (path, key)
print(f"ARC localisation check: {len(en)} matching, nonempty resources in each of {len(locales)} translated locales")
