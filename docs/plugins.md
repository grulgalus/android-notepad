# Plugins
Import: ⋮ → Plugins… → Import (`.js`, `.py`, `.wasm`, up to 4 MB). Tap a plugin to open its menu of actions.
An action gets the selection, or the whole document. No network or file access; import only code you trust.

## JavaScript and Python
Define `actions` (name → function), or a single `run(text)`. The first line `// @name X` or `# @name X` sets the title.
A function returns the new text, or an object / dict:

```json
{"text": "optional new text", "theme": {"bg": "#101418", "text": "#e3e3e8", "accent": "#7ab8ff", "bar": "#1c2228"}}
```

Python runs through Pyodide (standard library only).

## WASM
No imports. Exports:
- `memory`
- `alloc(len: i32) -> i32`
- `run(action: i32, ptr: i32, len: i32) -> i64`, returning `(ptr << 32) | len` of UTF-8 text
- optional `actions() -> i64`, newline-separated action names in the same encoding
