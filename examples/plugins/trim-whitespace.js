// @name Trim trailing spaces
function run(text) {
  return text.split('\n').map(l => l.trimEnd()).join('\n');
}
