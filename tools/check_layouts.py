"""Find every layout element that would crash at inflate time.

LayoutInflater throws "You must supply a layout_width attribute" only on the device,
so this walks all layout XML, resolves @style references, and reports any non-root
element that ends up without a layout_width.
"""
import os
import sys

from lxml import etree

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "res")
ANDROID = "{http://schemas.android.com/apk/res/android}"


def style_widths():
    """style name -> has layout_width defined"""
    out = {}
    values = os.path.join(RES, "values")
    for name in sorted(os.listdir(values)):
        if not name.endswith(".xml"):
            continue
        tree = etree.parse(os.path.join(values, name))
        for style in tree.iter("style"):
            key = style.get("name")
            has = any(i.get("name") == "android:layout_width" for i in style.iter("item"))
            out[key] = out.get(key, False) or has
    return out


def main():
    styles = style_widths()
    problems = []
    for dirpath, _, files in os.walk(RES):
        if os.path.basename(dirpath) != "layout":
            continue
        for name in sorted(files):
            if not name.endswith(".xml"):
                continue
            path = os.path.join(dirpath, name)
            tree = etree.parse(path)
            root = tree.getroot()
            if root.tag == "merge":
                continue
            for el in root.iter():
                if el is root:
                    continue
                # comments and processing instructions also show up in iter()
                if not isinstance(el.tag, str):
                    continue
                if el.tag in ("requestFocus", "include", "merge"):
                    continue
                if el.get(ANDROID + "layout_width") is not None:
                    continue
                style = el.get("style", "")
                style_name = style.split("/")[-1] if style else ""
                if style_name and styles.get(style_name):
                    continue
                problems.append((name, el.tag, el.get(ANDROID + "id", "-"), style_name or "-"))

    if not problems:
        print("OK: every non-root element has a layout_width")
    else:
        print("MISSING layout_width (%d):" % len(problems))
        for p in problems:
            print("   %-26s <%-12s> id=%s style=%s" % p)
        sys.exit(1)


if __name__ == "__main__":
    main()
