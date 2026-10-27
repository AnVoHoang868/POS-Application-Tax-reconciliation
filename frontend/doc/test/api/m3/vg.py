# V(G) xap xi = 1 + so diem quyet dinh (if, elif, for, while, except, IfExp, and/or moi toan hang them 1, comprehension for/if)
import ast, sys
files = ["app/modules/import_receipts/service.py","app/modules/suppliers/service.py","app/services/ledger.py",
         "app/modules/import_receipts/controller.py","app/modules/suppliers/controller.py"]
def vg(fn):
    n = 1
    for node in ast.walk(fn):
        if node is not fn and isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
            pass
        if isinstance(node, (ast.If, ast.For, ast.AsyncFor, ast.While, ast.ExceptHandler, ast.IfExp)): n += 1
        elif isinstance(node, ast.BoolOp): n += len(node.values) - 1
        elif isinstance(node, ast.comprehension): n += 1 + len(node.ifs)
    return n
for f in files:
    tree = ast.parse(open(f, encoding="utf-8").read())
    for node in ast.walk(tree):
        if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
            print(f"{vg(node):3d}  {f}:{node.lineno}  {node.name}")
