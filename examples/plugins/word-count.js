// @name Append word count
function run(text) {
  const n = text.split(/\s+/).filter(Boolean).length;
  return text + '\n\nWords: ' + n;
}
