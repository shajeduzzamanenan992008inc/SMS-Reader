"""Report Android string resource coverage and format-token differences."""

from collections import Counter
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1] / "app/src/main/res"
FORMAT = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z]")
ANDROID = "{http://schemas.android.com/apk/res/android}"
VISIBLE_ATTRIBUTES = ("text", "hint", "contentDescription", "tooltipText", "label")


def read_strings(path):
    return {
        node.attrib["name"]: node
        for node in ET.parse(path).getroot().findall("string")
        if "name" in node.attrib
    }


def format_tokens(node):
    return Counter(FORMAT.findall("".join(node.itertext()).replace("%%", "")))


def check_layouts(base):
    paths = sorted(ROOT.glob("layout*/*.xml"))
    errors = 0
    for path in paths:
        references = 0
        literals = 0
        unresolved = 0
        for node in ET.parse(path).iter():
            for attribute in VISIBLE_ATTRIBUTES:
                value = node.get(ANDROID + attribute, "")
                if value.startswith("@string/"):
                    references += 1
                    unresolved += int(value[8:] not in base)
                elif value and not value.startswith(("@", "?")):
                    literals += 1
        print(f"{path.relative_to(ROOT)}: references={references} literals={literals} unresolved={unresolved}")
        errors += literals + unresolved
    return errors


def main():
    base = read_strings(ROOT / "values/strings.xml")
    required = {key for key, node in base.items() if node.get("translatable") != "false"}
    paths = sorted(ROOT.glob("values-*/strings.xml"))
    if not paths:
        print("No locale resource files found.", file=sys.stderr)
        return 1
    print(f"Default strings: {len(base)}; translatable: {len(required)}; locales: {len(paths)}")
    errors = 0
    for path in paths:
        locale = read_strings(path)
        missing = sorted(required - locale.keys())
        blank = sorted(key for key in required & locale.keys() if not "".join(locale[key].itertext()).strip())
        formats = sorted(key for key in required & locale.keys() if format_tokens(base[key]) != format_tokens(locale[key]))
        print(f"{path.parent.name}: missing={len(missing)} blank={len(blank)} format_candidates={len(formats)}")
        if missing or blank or formats:
            print(f"  missing={missing} blank={blank} format_candidates={formats}")
            errors += len(missing) + len(blank) + len(formats)
    errors += check_layouts(base)
    return int(errors > 0)


if __name__ == "__main__":
    sys.exit(main())
