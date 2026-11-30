#!/usr/bin/env python3
# Narrows every <trusted-key> in gradle/verification-metadata.xml to the exact components
# (group, name, version) that are listed in the file and match it.
#
# Gradle writes trusted keys for whole groups. An artefact signed by a trusted key is then
# accepted without a checksum, so a new version or a new transitive dependency from that group
# would pass without its SHA-256 ever being recorded and reviewed. With the keys pinned to
# component versions, any artefact that is not in the file fails the build (Secure Development
# Requirements, KMP-02). Run this after every `--write-verification-metadata` (see README).
import re
import sys
import xml.etree.ElementTree as ET

NS = "https://schema.gradle.org/dependency-verification"
path = sys.argv[1] if len(sys.argv) > 1 else "gradle/verification-metadata.xml"
text = open(path, encoding="utf-8").read()
root = ET.fromstring(text)


def q(tag):
    return "{%s}%s" % (NS, tag)


components = [(c.get("group"), c.get("name"), c.get("version"))
              for c in root.find(q("components")).findall(q("component"))]


def matches(rule, component):
    for attr, value in zip(("group", "name", "version"), component):
        pattern = rule.get(attr)
        if pattern is None:
            continue
        if rule.get("regex") == "true":
            if not re.fullmatch(pattern, value):
                return False
        elif pattern != value:
            return False
    return True


pinned = set()
for key in root.find(q("configuration")).find(q("trusted-keys")).findall(q("trusted-key")):
    rules = [key] if key.get("group") else key.findall(q("trusting"))
    for rule in rules:
        for component in components:
            if matches(rule, component):
                pinned.add((key.get("id"),) + component)

lines = ["      <trusted-keys>"]
for key_id, group, name, version in sorted(pinned, key=lambda p: (p[1], p[2], p[3], p[0])):
    lines.append('         <trusted-key id="%s" group="%s" name="%s" version="%s"/>' % (key_id, group, name, version))
lines.append("      </trusted-keys>")
text, count = re.subn(r"      <trusted-keys>.*?</trusted-keys>", lambda _: "\n".join(lines), text, flags=re.S)
if count != 1:
    sys.exit("expected exactly one <trusted-keys> block in " + path)
open(path, "w", encoding="utf-8").write(text)
print("%d trusted keys pinned to component versions" % len(pinned))
