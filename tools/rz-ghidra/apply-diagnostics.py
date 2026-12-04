#!/usr/bin/env python3
"""Apply temporary Porter diagnostics to the pinned rz-ghidra/Ghidra sources."""
from pathlib import Path
import sys

if __import__("os").environ.get("PORTER_ENABLE_STACK_DIAGNOSTICS") != "1":
    print("PORTER stack diagnostics are disabled by default; set PORTER_ENABLE_STACK_DIAGNOSTICS=1 to opt in.")
    raise SystemExit(0)

root = Path(sys.argv[1])
rizin_scope = root / "src/RizinScope.cpp"
varmap = root / "ghidra/ghidra/Ghidra/Features/Decompiler/src/decompile/cpp/varmap.cc"

def replace_once(path: Path, old: str, new: str) -> None:
    source = path.read_text()
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"Expected exactly one diagnostic insertion point in {path}, found {count}")
    path.write_text(source.replace(old, new, 1))

replace_once(
    rizin_scope,
    "\t\tint4 paramIndex = -1;\n",
    "\t\tint4 paramIndex = -1;\n"
    "\t\tarch->addWarning(\"PORTER_DIAG_IMPORT name=\" + to_string(var->name) + "
    "\" offset=\" + to_string(addr.getOffset()) + \" size=\" + "
    "to_string(type->getSize()) + \" arg=\" + "
    "(rz_analysis_var_is_arg(var) ? \"true\" : \"false\") + "
    "\" typelock=\" + (typelock ? \"true\" : \"false\") + "
    "\" type=\" + type->getName());\n",
)

replace_once(
    varmap,
    '#include "varmap.hh"\n',
    '#include "varmap.hh"\n#include <sstream>\n',
)

replace_once(
    varmap,
    "  Address addr(space,first);\n",
    "  Address addr(space,first);\n"
    "  {\n"
    "    std::ostringstream porterDiag;\n"
    '    porterDiag << "PORTER_DIAG_UNMAP space=" << spc->getName()\n'
    '               << " first=" << first << " size=" << sz\n'
    '               << " parameter=" << (parameter ? "true" : "false");\n'
    "    fd->warningHeader(porterDiag.str());\n"
    "  }\n",
)

replace_once(
    varmap,
    "    Symbol *sym = overlap->getSymbol();\n",
    "    Symbol *sym = overlap->getSymbol();\n"
    "    {\n"
    "      std::ostringstream porterDiag;\n"
    '      porterDiag << "PORTER_DIAG_OVERLAP name=" << sym->getName()\n'
    '                 << " offset=" << overlap->getAddr().getOffset()\n'
    '                 << " size=" << overlap->getSize()\n'
    '                 << " flags=" << sym->getFlags()\n'
    '                 << " category=" << sym->getCategory();\n'
    "      fd->warningHeader(porterDiag.str());\n"
    "    }\n",
)

print("PORTER diagnostics applied and all four insertion points verified.")
