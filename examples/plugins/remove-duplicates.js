// @name Remove duplicate lines
function run(text) {
  return [...new Set(text.split('\n'))].join('\n');
}
