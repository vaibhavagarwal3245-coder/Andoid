// Node test for the Android toolchain host (mocked YoWASP module + mocked Kotlin KodexHost).
import assert from 'node:assert/strict';

const results = new Map();
const logs = [];
globalThis.window = {
  KodexHost: { onResult: (id, json) => results.set(id, JSON.parse(json)), log: (line) => logs.push(line) },
};
const host = await import('../app/src/main/assets/toolchain/host.js');

assert.deepEqual(host.buildTree({ 'work/a.c': 'x', 'work/inc/b.h': 'y' }), { work: { 'a.c': 'x', inc: { 'b.h': 'y' } } });

const good = { async runClang(args, files, options) {
  if (!args) return;
  options.stderr(new TextEncoder().encode('warning: demo\n'));
  return { work: { 'out.wasm': new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0]) } };
} };
let r = await host.compile({ args: ['clang'], files: { 'work/main.c': 'int main(){}' }, output: 'work/out.wasm' }, async () => good);
assert.equal(r.ok, true);
assert.match(r.diagnostics, /warning: demo/);
assert.ok(logs.some((l) => /Toolchain ready/.test(l)), 'log() must reach KodexHost.log');

// async entry point used by Kotlin: result is delivered through KodexHost.onResult
window.atharvCompileAsync(JSON.stringify({ id: 'req-1', args: ['clang'], files: { 'work/main.c': 'x' }, output: 'work/out.wasm' }));
await new Promise((resolve) => setTimeout(resolve, 50));
assert.ok(results.has('req-1'), 'result delivered');
assert.equal(results.get('req-1').ok, true);
console.log('android host.js: compile, log and async delivery OK');
