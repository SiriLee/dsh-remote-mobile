// Verifies the WebView compatibility patches in an isolated JS realm.
// The newer APIs are removed before the asset runs so each fallback is tested.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'

const assetUrl = new URL('../app/src/main/assets/dsh-compat.js', import.meta.url)
const source = readFileSync(assetUrl, 'utf8')
// Web APIs such as URL and AbortSignal are not JS built-ins of a vm realm.
const context = vm.createContext({ console, URL, AbortController, AbortSignal })

vm.runInContext(`
  delete Promise.withResolvers;
  delete Promise.try;
  delete AbortSignal.any;
  delete URL.canParse;
`, context)

const missing = vm.runInContext(
  `[typeof Promise.withResolvers, typeof Promise.try, typeof AbortSignal.any, typeof URL.canParse].join(',')`,
  context,
)
assert.equal(missing, 'undefined,undefined,undefined,undefined')

vm.runInContext(source, context)

const result = await vm.runInContext(`
  (async function () {
    const assert = (condition, message) => {
      if (!condition) throw new Error(message);
    };

    assert(typeof Promise.withResolvers === 'function', 'Promise.withResolvers should be installed');
    assert(typeof Promise.try === 'function', 'Promise.try should be installed');
    assert(typeof AbortSignal.any === 'function', 'AbortSignal.any should be installed');
    assert(typeof URL.canParse === 'function', 'URL.canParse should be installed');

    const resolved = Promise.withResolvers();
    resolved.resolve(42);
    assert((await resolved.promise) === 42, 'withResolvers should resolve');

    const rejected = Promise.withResolvers();
    rejected.reject(new Error('expected rejection'));
    let rejection = null;
    try {
      await rejected.promise;
    } catch (error) {
      rejection = error;
    }
    assert(rejection && rejection.message === 'expected rejection', 'withResolvers should reject');

    assert((await Promise.try((a, b) => a + b, 2, 3)) === 5, 'Promise.try should return the result');
    let syncThrow = null;
    try {
      await Promise.try(() => { throw new Error('sync failure'); });
    } catch (error) {
      syncThrow = error;
    }
    assert(syncThrow && syncThrow.message === 'sync failure', 'Promise.try should reject on a throw');

    assert(URL.canParse('https://example.com/path') === true, 'URL.canParse should accept absolute URLs');
    assert(URL.canParse('/path', 'https://example.com') === true, 'URL.canParse should accept a base');
    assert(URL.canParse('/path') === false, 'URL.canParse should require a valid base');
    assert(URL.canParse('not a url') === false, 'URL.canParse should reject invalid input');

    const empty = AbortSignal.any([]);
    assert(empty.aborted === false, 'AbortSignal.any([]) should not be aborted');

    const preAborted = new AbortController();
    const preReason = new Error('already aborted');
    preAborted.abort(preReason);
    const immediate = AbortSignal.any([preAborted.signal]);
    assert(immediate.aborted === true && immediate.reason === preReason, 'pre-aborted signal should propagate');

    const first = new AbortController();
    const second = new AbortController();
    const joined = AbortSignal.any([first.signal, second.signal]);
    let abortEvents = 0;
    joined.addEventListener('abort', () => { abortEvents += 1; });
    second.abort('second abort');
    assert(joined.aborted === true && joined.reason === 'second abort', 'later abort should propagate');
    assert(abortEvents === 1, 'joined signal should fire one abort event');
    first.abort('first abort');
    assert(abortEvents === 1, 'cleaned-up listeners should not refire');

    let invalid = null;
    try {
      AbortSignal.any([{}]);
    } catch (error) {
      invalid = error;
    }
    assert(invalid instanceof TypeError, 'AbortSignal.any should reject non-signals');

    return 'all compatibility patch tests passed';
  })()
`, context, { timeout: 5_000 })

console.log(result)

// Native implementations must win when the WebView is new enough.
const nativeContext = vm.createContext({ console, URL, AbortController, AbortSignal })
vm.runInContext(`
  globalThis.__sentinels = {
    withResolvers: function sentinelWithResolvers() {},
    promiseTry: function sentinelPromiseTry() {},
    abortAny: function sentinelAbortAny() {},
    canParse: function sentinelCanParse() {},
  };
  Object.defineProperty(Promise, 'withResolvers', {
    configurable: true, writable: true, value: __sentinels.withResolvers,
  });
  Object.defineProperty(Promise, 'try', {
    configurable: true, writable: true, value: __sentinels.promiseTry,
  });
  Object.defineProperty(AbortSignal, 'any', {
    configurable: true, writable: true, value: __sentinels.abortAny,
  });
  Object.defineProperty(URL, 'canParse', {
    configurable: true, writable: true, value: __sentinels.canParse,
  });
`, nativeContext)
vm.runInContext(source, nativeContext)
const preserved = vm.runInContext(`
  [
    Promise.withResolvers === __sentinels.withResolvers,
    Promise.try === __sentinels.promiseTry,
    AbortSignal.any === __sentinels.abortAny,
    URL.canParse === __sentinels.canParse,
  ].join(',')
`, nativeContext)
assert.equal(preserved, 'true,true,true,true')
console.log('native implementations are preserved')
