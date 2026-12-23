# Plugins
A plugin is a `.js` file with a `run(text)` function returning the new text.
It receives the selection, or the whole document if nothing is selected.
The first line `// @name My plugin` sets the menu name.

```js
// @name Reverse lines
function run(text) {
  return text.split('\n').reverse().join('\n');
}
```

Import: ⋮ → Plugins… → Import .js. Maximum size 200 kB.
Plugins have no network or file access, but they can read and replace your note text, so import only code you trust.
