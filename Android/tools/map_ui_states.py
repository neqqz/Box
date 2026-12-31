"""Export readable Kotlin state names and field aliases from JADX fallback output."""
import re
import sys
from pathlib import Path

# These aliases describe the roles of the 3.5.8 classes, not original R8 symbols.
aliases = {
    "O1Oi10": "MiGanViewModel",
    "iI00I1lII0I": "EraseScreen",
    "Ooii0O0": "BackgroundRemovalScreen",
    "I1liOoi": "BackgroundRemover",
    "lIOoi00O": "UpscaleTiles",
    "l1IooI": "RestoreTiles",
}
rows = [(key, "-", value, "inferred") for key, value in aliases.items()]
for path in sorted(Path(sys.argv[1]).glob("*.java")):
    code = path.read_text()
    state = re.search(r'"(\w+UiState)\(\w+=["]', code)
    if not state:
        continue
    rows.append((path.stem, "-", state[1], "toString"))
    # Scope field aliases to their declaring class. R8 reuses names across classes.
    for field in re.finditer(
        r'"(?:\w+UiState\(|, )(\w+)="\s+[^\n]*\n[^\n]*?= r\d+\.(\w+)\s',
        code[state.start():].split("return ", 1)[0],
    ):
        rows.append((path.stem, field[2], field[1], "toString"))
print("class\tmember\talias\tsource")
for row in rows:
    print(*row, sep="\t")

# Optional annotated copies for reading. Do not rewrite an ambiguous field access
# on another receiver with the same short R8 name.
if len(sys.argv) > 2:
    output = Path(sys.argv[2])
    output.mkdir(parents=True, exist_ok=True)
    names = {key: name for key, member, name, _ in rows if member == "-"}
    symbol = re.compile(r"\b(" + "|".join(map(re.escape, names)) + r")\b")
    for key, name in names.items():
        code = (Path(sys.argv[1]) / (key + ".java")).read_text()
        code = symbol.sub(lambda match: names[match[0]], code)
        for owner, member, alias, _ in rows:
            if key == owner and member != "-":
                code = code.replace(" " + member + ";", f" {member}; // {alias}", 1)
        (output / (name + ".java.txt")).write_text(code)
