/*
 * Compatibility patches for DSH web on older system WebViews.
 *
 * The installed DSH client uses a few standardized APIs that recent Chrome
 * versions provide but older Chromium-based WebViews do not. Without them the
 * client cannot open its connection stream (for example AbortSignal.any and
 * Promise.withResolvers). Every patch is installed only when the native API
 * is missing, so newer WebViews keep their native behavior untouched.
 */
(function () {
  'use strict';

  if (typeof Promise !== 'undefined') {
    if (typeof Promise.withResolvers !== 'function') {
      Object.defineProperty(Promise, 'withResolvers', {
        configurable: true,
        writable: true,
        value: function withResolvers() {
          var resolve;
          var reject;
          var promise = new this(function (res, rej) {
            resolve = res;
            reject = rej;
          });
          return { promise: promise, resolve: resolve, reject: reject };
        }
      });
    }

    if (typeof Promise.try !== 'function') {
      Object.defineProperty(Promise, 'try', {
        configurable: true,
        writable: true,
        value: function promiseTry(fn) {
          var args = Array.prototype.slice.call(arguments, 1);
          return new this(function (resolve) {
            resolve(fn.apply(undefined, args));
          });
        }
      });
    }
  }

  if (typeof URL !== 'undefined' && typeof URL.canParse !== 'function') {
    Object.defineProperty(URL, 'canParse', {
      configurable: true,
      writable: true,
      value: function canParse(url, base) {
        try {
          if (arguments.length > 1 && base !== undefined) {
            new URL(url, base);
          } else {
            new URL(url);
          }
          return true;
        } catch (error) {
          return false;
        }
      }
    });
  }

  if (
    typeof AbortSignal !== 'undefined' &&
    typeof AbortController !== 'undefined' &&
    typeof AbortSignal.any !== 'function'
  ) {
    Object.defineProperty(AbortSignal, 'any', {
      configurable: true,
      writable: true,
      value: function any(signals) {
        var controller = new AbortController();
        var list = Array.from(signals);
        var index;

        for (index = 0; index < list.length; index += 1) {
          if (!(list[index] instanceof AbortSignal)) {
            throw new TypeError(
              "Failed to execute 'any' on 'AbortSignal': parameter 1 is not of type 'AbortSignal'."
            );
          }
        }

        for (index = 0; index < list.length; index += 1) {
          if (list[index].aborted) {
            controller.abort(list[index].reason);
            return controller.signal;
          }
        }

        if (list.length === 0) {
          return controller.signal;
        }

        var subscriptions = [];
        var cleanup = function () {
          for (var i = 0; i < subscriptions.length; i += 1) {
            subscriptions[i][0].removeEventListener('abort', subscriptions[i][1]);
          }
          subscriptions.length = 0;
        };
        var onAbort = function (event) {
          var source = event.currentTarget;
          cleanup();
          controller.abort(source.reason);
        };

        for (index = 0; index < list.length; index += 1) {
          var signal = list[index];
          signal.addEventListener('abort', onAbort, { once: true });
          subscriptions.push([signal, onAbort]);
        }

        // A signal may have aborted between the check above and subscription.
        for (index = 0; index < list.length; index += 1) {
          if (list[index].aborted) {
            cleanup();
            controller.abort(list[index].reason);
            break;
          }
        }

        return controller.signal;
      }
    });
  }
})();
